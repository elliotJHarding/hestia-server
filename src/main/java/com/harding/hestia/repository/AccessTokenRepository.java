package com.harding.hestia.repository;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.token.GoogleOauthToken;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AccessTokenRepository extends JpaRepository<GoogleOauthToken, String> {

    String user(AppUser user);
}
