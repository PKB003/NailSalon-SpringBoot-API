package com.ttnails.booking_service.staff.controller;

import com.ttnails.booking_service.common.dto.ApiResponse;
import com.ttnails.booking_service.staff.dto.BranchRequest;
import com.ttnails.booking_service.staff.dto.BranchResponse;
import com.ttnails.booking_service.staff.service.BranchService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * API chi nhánh (S5-05). GET công khai để trang đặt lịch chọn chi nhánh; ghi chỉ ADMIN.
 * MVP 1 chi nhánh nên client cũ không truyền {@code branchId} vẫn chạy như trước.
 */
@RestController
@RequestMapping("/branches")
@RequiredArgsConstructor
public class BranchController {

    private final BranchService branchService;

    @GetMapping
    public ApiResponse<List<BranchResponse>> list(
            @RequestParam(defaultValue = "false") boolean includeInactive) {
        return ApiResponse.success(200, "Success", branchService.list(includeInactive));
    }

    @GetMapping("/default")
    public ApiResponse<BranchResponse> defaultBranch() {
        return ApiResponse.success(200, "Success", branchService.defaultBranch());
    }

    @GetMapping("/{id}")
    public ApiResponse<BranchResponse> get(@PathVariable Long id) {
        return ApiResponse.success(200, "Success", branchService.get(id));
    }

    @PostMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<BranchResponse> create(@Valid @RequestBody BranchRequest request) {
        return ApiResponse.success(200, "Success", branchService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public ApiResponse<BranchResponse> update(@PathVariable Long id,
                                              @Valid @RequestBody BranchRequest request) {
        return ApiResponse.success(200, "Success", branchService.update(id, request));
    }
}
