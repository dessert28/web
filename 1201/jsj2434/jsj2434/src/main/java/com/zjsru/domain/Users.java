package com.zjsru.domain;

import lombok.Data;

@Data
public class Users {
    private Integer id;
    private String username;
    private String password;
    private String email;
    private String phone;
    private String address;
    private Boolean status;

}
