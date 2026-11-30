package com.ttnails.booking_service.review.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Admin duyệt/từ chối review. */
@Data
public class ReviewModerateRequest {
    /** APPROVED | REJECTED */
    @NotBlank
    private String status;

    private String note;
}
