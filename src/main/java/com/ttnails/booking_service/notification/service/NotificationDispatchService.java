package com.ttnails.booking_service.notification.service;

import com.ttnails.booking_service.notification.model.NotificationChannel;
import com.ttnails.booking_service.notification.sender.NotificationSender;
import org.springframework.stereotype.Service;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Chọn adapter theo kênh; thêm provider mới chỉ cần thêm bean {@link NotificationSender}. */
@Service
public class NotificationDispatchService {

    private final Map<NotificationChannel, NotificationSender> senders =
            new EnumMap<>(NotificationChannel.class);

    public NotificationDispatchService(List<NotificationSender> senders) {
        for (NotificationSender sender : senders) {
            this.senders.put(sender.channel(), sender);
        }
    }

    public NotificationSender senderFor(NotificationChannel channel) {
        NotificationSender sender = senders.get(channel);
        if (sender == null) {
            throw new IllegalStateException("No notification sender for channel " + channel);
        }
        return sender;
    }
}
