package com.ttnails.booking_service.staff.service;

import com.ttnails.booking_service.common.exception.AppException;
import com.ttnails.booking_service.common.exception.ErrorCode;
import com.ttnails.booking_service.common.exception.NotFoundException;
import com.ttnails.booking_service.staff.dto.BranchRequest;
import com.ttnails.booking_service.staff.dto.BranchResponse;
import com.ttnails.booking_service.staff.entity.Branch;
import com.ttnails.booking_service.staff.repository.BranchRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Quản lý chi nhánh (S5-05). MVP vẫn chạy 1 chi nhánh nhưng mọi bảng nghiệp vụ đã có
 * {@code branch_id}; API này cho phép thêm/ sửa chi nhánh (timezone, giờ mở cửa) mà không
 * phải deploy lại code.
 */
@Service
@RequiredArgsConstructor
public class BranchService {

    private final BranchRepository branchRepository;

    @Transactional(readOnly = true)
    public List<BranchResponse> list(boolean includeInactive) {
        List<Branch> branches = includeInactive
                ? branchRepository.findAll()
                : branchRepository.findByActiveTrueOrderByIdAsc();
        return branches.stream()
                .sorted(java.util.Comparator.comparing(Branch::getId))
                .map(BranchResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public BranchResponse get(Long id) {
        return BranchResponse.from(require(id));
    }

    /** Chi nhánh mặc định khi client không chỉ định (tương thích contract cũ). */
    @Transactional(readOnly = true)
    public BranchResponse defaultBranch() {
        Branch branch = branchRepository.findFirstByActiveTrueOrderByIdAsc()
                .orElseThrow(() -> new NotFoundException("No active branch configured"));
        return BranchResponse.from(branch);
    }

    @Transactional
    public BranchResponse create(BranchRequest request) {
        Branch branch = Branch.builder()
                .name(request.getName().trim())
                .timezone(validTimezone(request.getTimezone()))
                .openTime(parseTime(request.getOpenTime(), "openTime"))
                .closeTime(parseTime(request.getCloseTime(), "closeTime"))
                .slotStepMinutes(request.getSlotStepMinutes() != null ? request.getSlotStepMinutes() : 30)
                .bufferMinutes(request.getBufferMinutes() != null ? request.getBufferMinutes() : 0)
                .phone(request.getPhone())
                .address(request.getAddress())
                .active(request.getActive() == null || request.getActive())
                .build();
        assertOpenBeforeClose(branch);
        return BranchResponse.from(branchRepository.save(branch));
    }

    @Transactional
    public BranchResponse update(Long id, BranchRequest request) {
        Branch branch = require(id);
        branch.setName(request.getName().trim());
        branch.setTimezone(validTimezone(request.getTimezone()));
        branch.setOpenTime(parseTime(request.getOpenTime(), "openTime"));
        branch.setCloseTime(parseTime(request.getCloseTime(), "closeTime"));
        if (request.getSlotStepMinutes() != null) {
            branch.setSlotStepMinutes(request.getSlotStepMinutes());
        }
        if (request.getBufferMinutes() != null) {
            branch.setBufferMinutes(request.getBufferMinutes());
        }
        branch.setPhone(request.getPhone());
        branch.setAddress(request.getAddress());
        if (request.getActive() != null) {
            branch.setActive(request.getActive());
        }
        assertOpenBeforeClose(branch);
        return BranchResponse.from(branchRepository.save(branch));
    }

    private Branch require(Long id) {
        return branchRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Branch not found with id: " + id));
    }

    private static String validTimezone(String timezone) {
        try {
            ZoneId.of(timezone);
        } catch (Exception ex) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
        return timezone;
    }

    private static LocalTime parseTime(String value, String field) {
        try {
            return LocalTime.parse(value);
        } catch (Exception ex) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }

    private static void assertOpenBeforeClose(Branch branch) {
        if (!branch.getOpenTime().isBefore(branch.getCloseTime())) {
            throw new AppException(ErrorCode.INVALID_REQUEST);
        }
    }
}
