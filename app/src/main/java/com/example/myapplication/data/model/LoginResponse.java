package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class LoginResponse {
    @SerializedName("token")
    public String token;

    @SerializedName("access_token")
    public String accessToken;

    @SerializedName("refresh_token")
    public String refreshToken;

    @SerializedName("expires_in")
    public long expiresIn;

    @SerializedName("user")
    public UserDto user;

    public String getEffectiveAccessToken() {
        if (accessToken != null && !accessToken.trim().isEmpty()) {
            return accessToken;
        }
        return token;
    }
}
