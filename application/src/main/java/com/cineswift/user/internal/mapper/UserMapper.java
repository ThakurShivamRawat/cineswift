package com.cineswift.user.internal.mapper;

import com.cineswift.user.api.dto.UserResponse;
import com.cineswift.user.internal.model.User;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;

@Mapper(componentModel = "spring")
public interface UserMapper {

    @Mapping(target = "fullName", source = "userFullName")
    @Mapping(target = "dob", source = "userDob")
    @Mapping(target = "email", source = "userEmail")
    @Mapping(target = "phoneNumber", source = "userPhoneNumber")
    @Mapping(target = "role", source = "userRole")
    @Mapping(target = "accountStatus", source = "userAccountStatus")
    UserResponse toResponse(User user);
}

