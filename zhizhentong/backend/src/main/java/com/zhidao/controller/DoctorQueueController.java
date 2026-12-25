package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.DoctorNoteRequest;
import com.zhidao.entity.BookingOrder;
import com.zhidao.entity.MedicalRecord;
import com.zhidao.service.DoctorPatientService;
import com.zhidao.vo.DoctorQueueItem;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * 医生工作台 · 今日门诊队列与接诊写回。
 *
 * <p>只对 DOCTOR/ADMIN 开放（见 SecurityConfig）。医生只能操作
 * {@code booking_order.doctor_id = 当前用户} 的预约；管理员用于核对。
 */
@RestController
@RequestMapping("/api/doctor/queue")
@RequiredArgsConstructor
public class DoctorQueueController {

    private final DoctorPatientService doctorPatientService;

    @GetMapping
    public ApiResult<List<DoctorQueueItem>> queue(
            @RequestParam(required = false)
            @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date) {
        return ApiResult.ok(doctorPatientService.queue(date));
    }

    @PostMapping("/{bookingId}/complete")
    public ApiResult<BookingOrder> complete(@PathVariable long bookingId,
                                            HttpServletRequest request) {
        return ApiResult.ok(doctorPatientService.completeVisit(bookingId, clientIp(request)));
    }

    @PostMapping("/{bookingId}/notes")
    public ApiResult<MedicalRecord> writeNote(@PathVariable long bookingId,
                                              @Valid @RequestBody DoctorNoteRequest req,
                                              HttpServletRequest request) {
        return ApiResult.ok(doctorPatientService.writeNote(bookingId, req, clientIp(request)));
    }

    private static String clientIp(HttpServletRequest req) {
        if (req == null) {
            return null;
        }
        String xff = req.getHeader("X-Forwarded-For");
        if (xff != null && !xff.isBlank()) {
            return xff.split(",")[0].trim();
        }
        return req.getRemoteAddr();
    }
}
