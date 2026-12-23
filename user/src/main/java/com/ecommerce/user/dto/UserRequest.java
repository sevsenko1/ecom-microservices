package com.ecommerce.user.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.groups.Default;
import lombok.Data;

@Data
public class UserRequest {

    /** Rules that only apply to registration. An update may leave fields out, they then keep their value. */
    public interface OnCreate extends Default {
    }

    @NotBlank(groups = OnCreate.class)
    private String userName;
    private String firstName;
    private String lastName;
    @NotBlank(groups = OnCreate.class)
    private String password;
    // @Email alone accepts "cat@email" and "cat@email.coö"; an empty value is left to @NotBlank
    @NotBlank(groups = OnCreate.class)
    @Email(regexp = "([^@\\s]+@([^@\\s.]+\\.)+[A-Za-z]{2,})?")
    private String email;
    private String phone;
    private AddressDTO address;
}
