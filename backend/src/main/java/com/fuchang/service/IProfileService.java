package com.fuchang.service;

import com.fuchang.dto.*;
import com.fuchang.vo.*;

public interface IProfileService {
    LoginVO join(OrganizerJoinDTO input);
    ProfileVO view(long id);
    UserDTO update(long id, ProfileDTO input, String header);
    UserDTO current(long id, String header);
}
