package com.ttnails.booking_service.staff.dto;

import com.ttnails.booking_service.staff.entity.Branch;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.format.DateTimeFormatter;

/**
 * Response chi nhánh (S5-05). Giữ dạng chuỗi {@code HH:mm} cho giờ mở/đóng cửa để
 * frontend hiển thị trực tiếp, kèm IANA timezone.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BranchResponse {

    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");

    private Long id;
    private String name;
    private String timezone;
    private String openTime;
    private String closeTime;
    private int slotStepMinutes;
    private int bufferMinutes;
    private String phone;
    private String address;
    private boolean active;

    public static BranchResponse from(Branch branch) {
        return BranchResponse.builder()
                .id(branch.getId())
                .name(branch.getName())
                .timezone(branch.getTimezone())
                .openTime(branch.getOpenTime() != null ? branch.getOpenTime().format(TIME) : null)
                .closeTime(branch.getCloseTime() != null ? branch.getCloseTime().format(TIME) : null)
                .slotStepMinutes(branch.getSlotStepMinutes())
                .bufferMinutes(branch.getBufferMinutes())
                .phone(branch.getPhone())
                .address(branch.getAddress())
                .active(branch.isActive())
                .build();
    }
}
