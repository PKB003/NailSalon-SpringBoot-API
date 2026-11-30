package com.ttnails.booking_service.review.dto;

import jakarta.validation.constraints.NotBlank;
import lombok.Data;

/** Admin trả lời review đã duyệt. */
@Data
public class ReviewReplyRequest {
    @NotBlank
    private String reply;
}
