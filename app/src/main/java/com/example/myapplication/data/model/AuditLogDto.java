package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class AuditLogDto {
    @SerializedName("id")
    public int id;

    @SerializedName("user_name")
    public String userName;

    @SerializedName("action")
    public String action;

    @SerializedName("entity_type")
    public String entityType;

    @SerializedName("entity_id")
    public Integer entityId;

    @SerializedName("details")
    public String details;

    @SerializedName("created_at")
    public String createdAt;
}
