package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;
import java.util.List;

public class UserDto {
    @SerializedName("id")
    public int id;

    @SerializedName("shop_id")
    public int shopId;

    @SerializedName("shop_name")
    public String shopName;

    @SerializedName("username")
    public String username;

    @SerializedName("full_name")
    public String fullName;

    @SerializedName("email")
    public String email;

    @SerializedName("phone")
    public String phone;

    @SerializedName("role")
    public String role;

    @SerializedName("permissions")
    public List<String> permissions;

    @SerializedName("is_active")
    public boolean isActive;
}
