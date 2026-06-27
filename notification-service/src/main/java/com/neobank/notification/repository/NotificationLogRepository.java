package com.neobank.notification.repository;

import com.neobank.notification.document.NotificationLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.stereotype.Repository;

@Repository
public interface NotificationLogRepository extends MongoRepository<NotificationLog, String> {

    Page<NotificationLog> findByUserUuid(String userUuid, Pageable pageable);

    boolean existsByEventIdAndChannel(String eventId, com.neobank.notification.document.NotificationChannel channel);
}
