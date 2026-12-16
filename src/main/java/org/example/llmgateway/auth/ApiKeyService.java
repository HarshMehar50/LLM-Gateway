package org.example.llmgateway.auth;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import org.springframework.stereotype.Service;

@Service
public class ApiKeyService {

    /** @param secret the key itself, which exists only here: it cannot be looked up later */
    public record CreatedKey(ApiKey details, String secret) {
    }

    private static final String MARKER = "gw_";
    private static final int PREFIX_LENGTH = 8;

    private final AccountRepository accounts;
    private final SecureRandom random = new SecureRandom();

    public ApiKeyService(AccountRepository accounts) {
        this.accounts = accounts;
    }

    public CreatedKey create(long teamId, Long userId, String name) {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        String secret = MARKER + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        return new CreatedKey(
                accounts.createKey(teamId, userId, name, secret.substring(0, PREFIX_LENGTH), hash(secret)), secret);
    }

    public Caller authenticate(String secret) {
        return accounts.findCaller(hash(secret))
                .orElseThrow(() -> new UnauthorizedException("The API key is not valid"));
    }

    /** A plain fast hash is enough because keys are long and random, unlike passwords. */
    private static String hash(String secret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("Every Java platform has SHA-256", e);
        }
    }
}
