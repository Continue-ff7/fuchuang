package com.fuchang.service;

import com.fuchang.dto.UserDTO;
import org.springframework.web.multipart.MultipartFile;

public interface IMediaService {
    record Image(String mime, byte[] body) {}
    String upload(UserDTO user, String kind, MultipartFile file);
    Image read(String id, UserDTO viewer);
    String bind(long owner, String kind, String id, Long eventId, String previous);
    void cleanup();
}
