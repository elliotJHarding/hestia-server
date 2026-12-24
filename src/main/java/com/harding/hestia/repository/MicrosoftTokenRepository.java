package com.harding.hestia.repository;

import com.harding.hestia.entity.user.token.MicrosoftOauthToken;
import org.springframework.data.repository.ListCrudRepository;

public interface MicrosoftTokenRepository extends ListCrudRepository<MicrosoftOauthToken, Long> {
}
