package com.example.restorekey; // TODO: 自プロジェクトのパッケージ名に置き換える

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.webauthn4j.WebAuthnManager;
import com.webauthn4j.converter.AttestedCredentialDataConverter;
import com.webauthn4j.converter.util.ObjectConverter;
import com.webauthn4j.credential.CredentialRecord;
import com.webauthn4j.credential.CredentialRecordImpl;
import com.webauthn4j.data.AuthenticationData;
import com.webauthn4j.data.AuthenticationParameters;
import com.webauthn4j.data.PublicKeyCredentialParameters;
import com.webauthn4j.data.PublicKeyCredentialType;
import com.webauthn4j.data.RegistrationData;
import com.webauthn4j.data.RegistrationParameters;
import com.webauthn4j.data.attestation.authenticator.AttestedCredentialData;
import com.webauthn4j.data.attestation.statement.COSEAlgorithmIdentifier;
import com.webauthn4j.data.client.Origin;
import com.webauthn4j.data.client.challenge.DefaultChallenge;
import com.webauthn4j.server.ServerProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Restore Credentials（ゼロタップサインイン）のサーバー側検証。
 * 標準WebAuthn検証方式。WebAuthn4Jを直接使う（Spring SecurityのwebAuthn() DSLは使わない）。
 *
 * 前提・注意:
 * - restore keyのassertionは uv=false / up=true で来る。userVerificationRequired=false で検証する
 * - originは android:apk-key-hash:<署名証明書SHA-256のbase64url> 形式。許可リストで照合する
 * - RP IDはドメイン。assetlinks.json の配置が別途必要（server/assetlinks.json 参照）
 * - restore keyは通常のパスキーと区別して保存する（このテーブル自体が専用なので区別済み）
 */
@Service
public class RestoreKeyService {

    private final RestoreKeyProperties properties;
    private final RestoreKeyRepository repository;
    private final ChallengeStore challengeStore;
    private final WebAuthnManager webAuthnManager = WebAuthnManager.createNonStrictWebAuthnManager();
    private final ObjectConverter objectConverter = new ObjectConverter();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private final SecureRandom secureRandom = new SecureRandom();

    public RestoreKeyService(RestoreKeyProperties properties,
                             RestoreKeyRepository repository,
                             ChallengeStore challengeStore) {
        this.properties = properties;
        this.repository = repository;
        this.challengeStore = challengeStore;
    }

    // ---------- 登録（認証済み） ----------

    /** PublicKeyCredentialCreationOptionsJSON相当を返す。challengeIdは検証時に一緒に送り返してもらう */
    public Map<String, Object> registrationOptions(String userId) {
        byte[] challenge = randomBytes(32);
        String challengeId = UUID.randomUUID().toString();
        challengeStore.put(challengeId, new ChallengeStore.Entry(
                challenge, userId, ChallengeStore.Purpose.REGISTRATION,
                ChallengeStore.expiryFromNow(properties.challengeTtlSeconds())));

        Map<String, Object> options = new LinkedHashMap<>();
        options.put("challenge", b64url(challenge));
        options.put("rp", Map.of("id", properties.rpId(), "name", properties.rpName()));
        options.put("user", Map.of(
                "id", b64url(userHandle(userId)),
                // TODO: 表示名は実ユーザー情報に合わせてよい（restore keyでは画面に出ない）
                "name", userId,
                "displayName", userId));
        // Google Play servicesはES256（-7）でrestore keyを生成する
        options.put("pubKeyCredParams", List.of(Map.of("type", "public-key", "alg", -7)));
        options.put("attestation", "none");
        options.put("authenticatorSelection", Map.of(
                "requireResidentKey", true,
                "residentKey", "required",
                "userVerification", "required"));
        // excludeCredentialsは付けない: 同一端末での再作成は上書きでよい（端末側は1鍵のみ保持）
        return Map.of("challengeId", challengeId, "options", options);
    }

    /** createCredential() の responseJson を検証して公開鍵を保存する */
    public void register(String userId, String challengeId, String responseJson) {
        ChallengeStore.Entry entry = consume(challengeId, ChallengeStore.Purpose.REGISTRATION);
        if (!userId.equals(entry.userId())) {
            throw unauthorized();
        }
        String origin = extractOrigin(responseJson);

        RegistrationData data = webAuthnManager.parseRegistrationResponseJSON(responseJson);
        ServerProperty serverProperty = new ServerProperty(
                new Origin(origin), properties.rpId(), new DefaultChallenge(entry.challenge()), null);
        RegistrationParameters params = new RegistrationParameters(
                serverProperty,
                List.of(new PublicKeyCredentialParameters(
                        PublicKeyCredentialType.PUBLIC_KEY, COSEAlgorithmIdentifier.ES256)),
                false, // userVerificationRequired: restore keyでは要求しない
                true); // userPresenceRequired
        webAuthnManager.verify(data, params);

        AttestedCredentialData attested =
                data.getAttestationObject().getAuthenticatorData().getAttestedCredentialData();
        byte[] credentialId = attested.getCredentialId();
        long signCount = data.getAttestationObject().getAuthenticatorData().getSignCount();
        byte[] serialized = new AttestedCredentialDataConverter(objectConverter).convert(attested);

        repository.save(new RestoreKeyRepository.RestoreKeyRecord(
                credentialId, userId, serialized, signCount, Instant.now(), null, null));
    }

    // ---------- 認証（未認証、新端末） ----------

    /** PublicKeyCredentialRequestOptionsJSON相当。ユーザーは未特定なのでallowCredentialsは空 */
    public Map<String, Object> authenticationOptions() {
        byte[] challenge = randomBytes(32);
        String challengeId = UUID.randomUUID().toString();
        challengeStore.put(challengeId, new ChallengeStore.Entry(
                challenge, null, ChallengeStore.Purpose.AUTHENTICATION,
                ChallengeStore.expiryFromNow(properties.challengeTtlSeconds())));

        Map<String, Object> options = new LinkedHashMap<>();
        options.put("challenge", b64url(challenge));
        options.put("rpId", properties.rpId());
        options.put("allowCredentials", List.of());
        // 無言で実行されるため "required" でもAndroid側で discouraged に落とされる。最初から明示する
        options.put("userVerification", "discouraged");
        return Map.of("challengeId", challengeId, "options", options);
    }

    /** getCredential() の authenticationResponseJson を検証し、ユーザーIDを返す */
    public String authenticate(String challengeId, String responseJson) {
        ChallengeStore.Entry entry = consume(challengeId, ChallengeStore.Purpose.AUTHENTICATION);
        String origin = extractOrigin(responseJson);
        byte[] credentialId = extractCredentialId(responseJson);

        RestoreKeyRepository.RestoreKeyRecord record = repository.findByCredentialId(credentialId)
                .filter(r -> !r.isRevoked())
                .orElseThrow(RestoreKeyService::unauthorized);

        // userHandleが登録時と一致するか確認（鍵とアカウントの取り違え防止）
        byte[] userHandle = extractUserHandle(responseJson);
        if (userHandle != null && !MessageDigest.isEqual(userHandle, userHandle(record.userId()))) {
            throw unauthorized();
        }

        AttestedCredentialData attested = new AttestedCredentialDataConverter(objectConverter)
                .convert(record.attestedCredentialData());
        CredentialRecord credentialRecord = new CredentialRecordImpl(
                null,   // attestationStatement（attestation: none なので不要）
                null,   // uvInitialized
                null,   // backupEligible
                null,   // backupState
                record.signCount(),
                attested,
                null,   // authenticatorExtensions
                null,   // clientData
                null,   // clientExtensions
                null);  // transports

        AuthenticationData data = webAuthnManager.parseAuthenticationResponseJSON(responseJson);
        ServerProperty serverProperty = new ServerProperty(
                new Origin(origin), properties.rpId(), new DefaultChallenge(entry.challenge()), null);
        AuthenticationParameters params = new AuthenticationParameters(
                serverProperty,
                credentialRecord,
                List.of(credentialId),
                false, // userVerificationRequired: uv=false を受け入れる（restore keyの前提）
                true); // userPresenceRequired: up=true は要求する
        // 署名・チャレンジ・origin・RP ID・sign_count（単調増加）の検証はWebAuthn4Jが行う
        webAuthnManager.verify(data, params);

        long newSignCount = data.getAuthenticatorData().getSignCount();
        repository.updateSignCount(credentialId, newSignCount, Instant.now());
        return record.userId();
    }

    // ---------- 失効 ----------

    /** サインアウト・退会・パスワード変更・全端末サインアウト時に呼ぶ */
    public void revokeAllForUser(String userId) {
        repository.revokeAllByUserId(userId, Instant.now());
    }

    // ---------- 内部処理 ----------

    private ChallengeStore.Entry consume(String challengeId, ChallengeStore.Purpose purpose) {
        ChallengeStore.Entry entry = challengeStore.consume(challengeId)
                .orElseThrow(RestoreKeyService::unauthorized);
        if (entry.purpose() != purpose) {
            throw unauthorized();
        }
        return entry;
    }

    /** clientDataJSONからoriginを取り出し、許可リストと照合する */
    private String extractOrigin(String responseJson) {
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            String clientDataB64 = root.path("response").path("clientDataJSON").asText();
            JsonNode clientData = objectMapper.readTree(Base64.getUrlDecoder().decode(clientDataB64));
            String origin = clientData.path("origin").asText();
            if (!properties.allowedOrigins().contains(origin)) {
                throw unauthorized();
            }
            return origin;
        } catch (ResponseStatusException e) {
            throw e;
        } catch (Exception e) {
            throw unauthorized();
        }
    }

    private byte[] extractCredentialId(String responseJson) {
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            return Base64.getUrlDecoder().decode(root.path("id").asText());
        } catch (Exception e) {
            throw unauthorized();
        }
    }

    private byte[] extractUserHandle(String responseJson) {
        try {
            JsonNode root = objectMapper.readTree(responseJson);
            String userHandle = root.path("response").path("userHandle").asText(null);
            return userHandle == null ? null : Base64.getUrlDecoder().decode(userHandle);
        } catch (Exception e) {
            throw unauthorized();
        }
    }

    /**
     * WebAuthnのuser.id（1〜64バイト）。ユーザーIDそのものではなく
     * SHA-256ハッシュを使い、個人情報を端末側に残さない。
     * TODO: 既に不透明な内部ID（UUID等）があるならそちらでもよいが、登録と認証で一貫させること
     */
    private byte[] userHandle(String userId) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(userId.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private byte[] randomBytes(int length) {
        byte[] bytes = new byte[length];
        secureRandom.nextBytes(bytes);
        return bytes;
    }

    private static String b64url(byte[] bytes) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static ResponseStatusException unauthorized() {
        // 失敗理由の詳細は返さない（鍵の有無等を漏らさない）
        return new ResponseStatusException(HttpStatus.UNAUTHORIZED);
    }
}
