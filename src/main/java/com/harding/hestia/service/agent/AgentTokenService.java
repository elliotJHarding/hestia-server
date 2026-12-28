package com.harding.hestia.service.agent;

import com.harding.hestia.service.crypto.Secrets;
import com.harding.hestia.entity.agent.AgentToken;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AgentTokenRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Issues, finds and revokes the household agent's bearer tokens. */
@Service
public class AgentTokenService {

    private static final String TOKEN_PREFIX = "hst_";

    private final AgentTokenRepository repository;

    public AgentTokenService(AgentTokenRepository repository) {
        this.repository = repository;
    }

    /** The token text is returned once, here. Only its hash is stored. */
    public record IssuedToken(AgentToken token, String secret) {
    }

    @Transactional
    public IssuedToken issue(AppUser member, AgentTokenClass tokenClass) {
        return issue(householdOf(member), tokenClass, member);
    }

    @Transactional
    public IssuedToken issue(FamilyGroup household, AgentTokenClass tokenClass, AppUser createdBy) {
        String secret = TOKEN_PREFIX + Secrets.random();
        AgentToken token = repository.save(new AgentToken(household, tokenClass, Secrets.hash(secret), createdBy));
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
        return repository.findByTokenHash(Secrets.hash(secret));
    }

    private static FamilyGroup householdOf(AppUser member) {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Agent tokens belong to a household. Create or join a household first.");
        }
        return member.getFamilyGroup();
    }
}
