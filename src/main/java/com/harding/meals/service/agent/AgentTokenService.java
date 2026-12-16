package com.harding.meals.service.agent;

import com.harding.meals.entity.agent.AgentToken;
import com.harding.meals.entity.agent.AgentTokenClass;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.entity.user.FamilyGroup;
import com.harding.meals.repository.AgentTokenRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.HexFormat;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Issues, finds and revokes the household agent's bearer tokens. */
@Service
public class AgentTokenService {

    private static final String TOKEN_PREFIX = "hst_";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AgentTokenRepository repository;

    public AgentTokenService(AgentTokenRepository repository) {
        this.repository = repository;
    }

    /** The token text is returned once, here. Only its hash is stored. */
    public record IssuedToken(AgentToken token, String secret) {
    }

    @Transactional
    public IssuedToken issue(AppUser member, AgentTokenClass tokenClass) {
        String secret = TOKEN_PREFIX + randomText();
        AgentToken token = repository.save(new AgentToken(householdOf(member), tokenClass, hash(secret), member));
        return new IssuedToken(token, secret);
    }

    @Transactional(readOnly = true)
    public List<AgentToken> tokensOf(AppUser member) {
        return repository.findAllByHouseholdOrderByCreatedAt(householdOf(member));
    }

    @Transactional
    public void revoke(AppUser member, UUID tokenId) {
        AgentToken token = repository.findById(tokenId)
                .filter(found -> found.getHousehold().getUuid().equals(householdOf(member).getUuid()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
        repository.delete(token);
    }

    @Transactional(readOnly = true)
    public Optional<AgentToken> find(String secret) {
        return repository.findByTokenHash(hash(secret));
    }

    private static FamilyGroup householdOf(AppUser member) {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Agent tokens belong to a household. Create or join a household first.");
        }
        return member.getFamilyGroup();
    }

    private static String randomText() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    private static String hash(String secret) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(secret.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
