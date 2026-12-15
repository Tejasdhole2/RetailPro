package com.example.myapplication.ui.auth;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.example.myapplication.data.model.LoginResponse;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.util.Resource;
import java.util.Map;

public class AuthViewModel extends AndroidViewModel {
    private final RetailRepository repository;

    public AuthViewModel(@NonNull Application application) {
        super(application);
        this.repository = new RetailRepository(application);
    }

    public LiveData<Resource<LoginResponse>> login(String username, String password) {
        return repository.login(username, password);
    }

    public LiveData<Resource<Map<String, Boolean>>> getSetupStatus() {
        return repository.getSetupStatus();
    }

    public LiveData<Resource<LoginResponse>> setupAdmin(Map<String, Object> body) {
        return repository.setupAdmin(body);
    }

    public LiveData<Resource<LoginResponse>> registerShop(Map<String, Object> body) {
        return repository.registerShop(body);
    }

    public LiveData<Resource<Object>> forgotPassword(Map<String, Object> body) {
        return repository.forgotPassword(body);
    }
}
