package com.ttnails.booking_service.staff.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

/**
 * POST/PUT /branches (S5-05). Cho phép cấu hình chi nhánh mới mà không sửa code;
 * mọi giá trị giờ theo timezone của chính chi nhánh.
 */
@Data
public class BranchRequest {

    @NotBlank(message = "Name is required")
    private String name;

    /** IANA timezone, ví dụ Europe/Berlin. */
    @NotBlank(message = "Timezone is required")
    private String timezone;

    @NotBlank(message = "openTime is required")
    @Pattern(regexp = "\\d{2}:\\d{2}", message = "openTime must have format HH:mm")
    private String openTime;

    @NotBlank(message = "closeTime is required")
    @Pattern(regexp = "\\d{2}:\\d{2}", message = "closeTime must have format HH:mm")
    private String closeTime;

    @Min(5)
    @Max(120)
    private Integer slotStepMinutes;

    @Min(0)
    @Max(120)
    private Integer bufferMinutes;

    private String phone;
    private String address;
    private Boolean active;
}
