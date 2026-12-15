package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class CategoryDto {
    @SerializedName("id")
    public int id;

    @SerializedName("name")
    public String name;

    @SerializedName("description")
    public String description;

    @Override
    public String toString() {
        return name != null ? name : "";
    }
}
