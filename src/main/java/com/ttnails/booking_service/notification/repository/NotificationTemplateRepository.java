package com.ttnails.booking_service.notification.repository;

import com.ttnails.booking_service.notification.entity.NotificationTemplate;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;

public interface NotificationTemplateRepository extends JpaRepository<NotificationTemplate, Long> {

    Optional<NotificationTemplate> findFirstByCodeAndLocaleAndActiveTrueOrderByVersionDesc(
            String code, String locale);

    List<NotificationTemplate> findByCodeAndLocaleAndActiveTrueOrderByVersionDesc(
            String code, String locale);

    List<NotificationTemplate> findByCodeOrderByLocaleAscVersionDesc(String code);

    List<NotificationTemplate> findAllByOrderByCodeAscLocaleAscVersionDesc();
}
