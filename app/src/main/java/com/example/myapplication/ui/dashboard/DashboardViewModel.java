package com.example.myapplication.ui.dashboard;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.example.myapplication.data.model.DashboardDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.util.Resource;

public class DashboardViewModel extends AndroidViewModel {
    private final RetailRepository repository;

    public DashboardViewModel(@NonNull Application application) {
        super(application);
        this.repository = new RetailRepository(application);
    }

    public LiveData<Resource<DashboardDto>> loadDashboard() {
        return repository.getDashboard();
    }

    public LiveData<Integer> getPendingBillsCount() {
        return repository.getPendingBillsCount();
    }

    public LiveData<Resource<String>> syncPendingBills() {
        return repository.syncPendingBills();
    }
}
