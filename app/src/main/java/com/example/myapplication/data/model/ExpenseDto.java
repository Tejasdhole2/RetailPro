package com.example.myapplication.data.model;

import com.google.gson.annotations.SerializedName;

public class ExpenseDto {
    @SerializedName("id")
    public int id;

    @SerializedName("user_name")
    public String userName;

    @SerializedName("category")
    public String category;

    @SerializedName("title")
    public String title;

    @SerializedName("amount")
    public double amount;

    @SerializedName("payment_method")
    public String paymentMethod;

    @SerializedName("expense_date")
    public String expenseDate;

    @SerializedName("notes")
    public String notes;
}
