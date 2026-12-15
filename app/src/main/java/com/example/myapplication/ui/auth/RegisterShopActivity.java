package com.example.myapplication.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.Toast;
import androidx.lifecycle.ViewModelProvider;
import com.example.myapplication.MainActivity;
import com.example.myapplication.databinding.ActivityRegisterShopBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.Resource;
import java.util.HashMap;
import java.util.Map;

public class RegisterShopActivity extends BaseActivity {
    public static final String EXTRA_FIRST_OWNER = "extra_first_owner";

    private ActivityRegisterShopBinding binding;
    private AuthViewModel viewModel;
    private boolean isFirstOwner = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityRegisterShopBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        isFirstOwner = getIntent().getBooleanExtra(EXTRA_FIRST_OWNER, false);
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.tvRegHeading.setText(isFirstOwner ? "Initialize Primary Shop Owner" : "Register New Electrical Shop");

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);
        binding.btnSubmitRegister.setOnClickListener(v -> submitRegistration());
    }

    private void submitRegistration() {
        String shopName = txt(binding.etShopName);
        String fullName = txt(binding.etFullName);
        String phone = txt(binding.etPhone);
        String email = txt(binding.etEmail);
        String username = txt(binding.etUsername);
        String pass = binding.etPassword.getText() != null ? binding.etPassword.getText().toString() : "";
        String confirm = binding.etConfirmPassword.getText() != null ? binding.etConfirmPassword.getText().toString() : "";

        if (shopName.isEmpty() || fullName.isEmpty() || username.isEmpty() || pass.length() < 6) {
            showError("Shop name, full name, username, and 6+ char password are required.");
            return;
        }
        if (!pass.equals(confirm)) {
            showError("Passwords do not match.");
            return;
        }

        Map<String, Object> body = new HashMap<>();
        body.put("shop_name", shopName);
        body.put("full_name", fullName);
        if (!phone.isEmpty()) body.put("phone", phone);
        if (!email.isEmpty()) body.put("email", email);
        body.put("username", username);
        body.put("password", pass);

        binding.tvRegError.setVisibility(View.GONE);
        (isFirstOwner ? viewModel.setupAdmin(body) : viewModel.registerShop(body)).observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.progressReg.setVisibility(View.VISIBLE);
                binding.btnSubmitRegister.setEnabled(false);
            } else {
                binding.progressReg.setVisibility(View.GONE);
                binding.btnSubmitRegister.setEnabled(true);
                if (res.status == Resource.Status.SUCCESS) {
                    Toast.makeText(this, "Shop registered and signed in!", Toast.LENGTH_SHORT).show();
                    Intent intent = new Intent(this, MainActivity.class);
                    intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    finish();
                } else {
                    showError(res.message != null ? res.message : "Registration failed.");
                }
            }
        });
    }

    private void showError(String msg) {
        binding.tvRegError.setText(msg);
        binding.tvRegError.setVisibility(View.VISIBLE);
    }

    private String txt(com.google.android.material.textfield.TextInputEditText et) {
        return et.getText() != null ? et.getText().toString().trim() : "";
    }
}
