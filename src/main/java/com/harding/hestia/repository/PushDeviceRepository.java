package com.harding.hestia.repository;

import com.harding.hestia.entity.push.PushDevice;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PushDeviceRepository extends JpaRepository<PushDevice, Long> {

    Optional<PushDevice> findByToken(String token);

    List<PushDevice> findAllByOwner(AppUser owner);

    @Transactional
    void deleteAllByTokenIn(Collection<String> tokens);
}
