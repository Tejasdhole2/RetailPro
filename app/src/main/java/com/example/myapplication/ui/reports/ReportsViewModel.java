package com.example.myapplication.ui.reports;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.example.myapplication.data.model.ProductAnalyticsDto;
import com.example.myapplication.data.model.ProfitAnalyticsDto;
import com.example.myapplication.data.model.SalesAnalyticsDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.util.Resource;

public class ReportsViewModel extends AndroidViewModel {
    private final RetailRepository repository;

    public ReportsViewModel(@NonNull Application application) {
        super(application);
        this.repository = new RetailRepository(application);
    }

    public LiveData<Resource<SalesAnalyticsDto>> loadSales(String period, String start, String end) {
        return repository.getSalesAnalytics(period, start, end);
    }

    public LiveData<Resource<ProfitAnalyticsDto>> loadProfit(String start, String end) {
        return repository.getProfitAnalytics(start, end);
    }

    public LiveData<Resource<ProductAnalyticsDto>> loadProducts(String start, String end) {
        return repository.getProductAnalytics(start, end);
    }

    public LiveData<Resource<byte[]>> exportReport(String format, String start, String end) {
        return repository.exportReport(format, start, end);
    }

    public LiveData<Resource<java.util.Map<String, Object>>> loadSummary(String start, String end) {
        return repository.getReportSummary(start, end);
    }
}
