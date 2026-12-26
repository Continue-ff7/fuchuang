package com.fuchang.controller;

import com.fuchang.dto.Result;
import com.fuchang.dto.UserDTO;
import com.fuchang.service.IMediaService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/files")
public class MediaController {
    private final IMediaService media;

    @PostMapping
    public Result<String> upload(@AuthenticationPrincipal UserDTO user, @RequestParam String kind,
                                 @RequestParam MultipartFile file) {
        return Result.ok(media.upload(user, kind, file));
    }

    /** 图片直接返回字节和真实类型，禁止缓存草稿等私有响应。 */
    @GetMapping("/{id}")
    public ResponseEntity<byte[]> image(@PathVariable String id, @AuthenticationPrincipal UserDTO user) {
        var image = media.read(id, user);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .contentType(MediaType.parseMediaType(image.mime())).body(image.body());
    }
}
