package com.fuchang.controller;

import com.fuchang.dto.*;
import com.fuchang.service.IProfileService;
import com.fuchang.vo.*;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api")
public class ProfileController {
    private final IProfileService profiles;

    @PostMapping("/auth/organizer")
    public Result<LoginVO> join(@RequestBody @Valid OrganizerJoinDTO dto) {
        return Result.ok(profiles.join(dto));
    }

    @GetMapping("/profiles/{id}")
    public Result<ProfileVO> profile(@PathVariable long id) {
        return Result.ok(profiles.view(id));
    }

    @PutMapping("/profiles/me")
    public Result<UserDTO> update(@AuthenticationPrincipal UserDTO user, @RequestBody @Valid ProfileDTO dto,
                                  @RequestHeader("Authorization") String header) {
        return Result.ok(profiles.update(user.id(), dto, header));
    }
}
