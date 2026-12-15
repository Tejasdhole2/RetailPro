package com.example.myapplication.ui.products;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import com.example.myapplication.data.model.CategoryDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.model.SupplierDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.util.Resource;
import java.util.List;
import java.util.Map;

public class ProductsViewModel extends AndroidViewModel {
    private final RetailRepository repository;

    public ProductsViewModel(@NonNull Application application) {
        super(application);
        this.repository = new RetailRepository(application);
    }

    public LiveData<Resource<List<ProductDto>>> loadProducts(
            int page, String search, Integer categoryId, String sortBy, String stockStatus) {
        return repository.getProducts(page, 50, search, categoryId, null, sortBy, stockStatus);
    }

    public LiveData<Resource<List<CategoryDto>>> loadCategories() {
        return repository.getCategories();
    }

    public LiveData<Resource<List<SupplierDto>>> loadSuppliers() {
        return repository.getSuppliers("");
    }

    public LiveData<Resource<ProductDto>> createProduct(Map<String, Object> body) {
        return repository.createProduct(body);
    }

    public LiveData<Resource<String>> uploadImage(android.graphics.Bitmap bitmap) {
        return repository.uploadProductImage(bitmap);
    }

    public LiveData<Resource<ProductDto>> updateProduct(int id, Map<String, Object> body) {
        return repository.updateProduct(id, body);
    }

    public LiveData<Resource<Object>> deleteProduct(int id) {
        return repository.deleteProduct(id);
    }
}
