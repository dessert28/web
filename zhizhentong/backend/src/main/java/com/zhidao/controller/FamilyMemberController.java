package com.zhidao.controller;

import com.zhidao.common.ApiResult;
import com.zhidao.dto.FamilyMemberRequest;
import com.zhidao.security.CurrentUser;
import com.zhidao.service.FamilyMemberService;
import com.zhidao.vo.FamilyMemberView;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/** 患者家庭成员 / 代管档案管理（本人数据仍走档案接口）。 */
@RestController
@RequestMapping("/api/patient/members")
@RequiredArgsConstructor
public class FamilyMemberController {

    private final FamilyMemberService memberService;

    @GetMapping
    public ApiResult<List<FamilyMemberView>> list() {
        return ApiResult.ok(memberService.list(CurrentUser.id()));
    }

    @PostMapping
    public ApiResult<FamilyMemberView> create(@Valid @RequestBody FamilyMemberRequest req) {
        return ApiResult.ok(memberService.create(CurrentUser.id(), req));
    }

    @PutMapping("/{id}")
    public ApiResult<FamilyMemberView> update(@PathVariable long id,
                                              @Valid @RequestBody FamilyMemberRequest req) {
        return ApiResult.ok(memberService.update(CurrentUser.id(), id, req));
    }

    @DeleteMapping("/{id}")
    public ApiResult<Void> delete(@PathVariable long id) {
        memberService.delete(CurrentUser.id(), id);
        return ApiResult.ok();
    }
}
