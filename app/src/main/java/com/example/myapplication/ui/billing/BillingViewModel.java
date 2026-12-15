package com.example.myapplication.ui.billing;

import android.app.Application;
import androidx.annotation.NonNull;
import androidx.lifecycle.AndroidViewModel;
import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.CreateBillRequest;
import com.example.myapplication.data.model.CustomerDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.util.Resource;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public class BillingViewModel extends AndroidViewModel {
    public static class CartItem {
        public final ProductDto product;
        public int quantity;

        public CartItem(ProductDto product, int quantity) {
            this.product = product;
            this.quantity = quantity;
        }
    }

    private final RetailRepository repository;
    private final MutableLiveData<List<CartItem>> cartLiveData = new MutableLiveData<>(new ArrayList<>());
    private final MutableLiveData<CustomerDto> selectedCustomer = new MutableLiveData<>(null);
    private double discountPercent = 0.0;
    private String pendingRequestId = UUID.randomUUID().toString();

    public BillingViewModel(@NonNull Application application) {
        super(application);
        this.repository = new RetailRepository(application);
    }

    public LiveData<List<CartItem>> getCart() {
        return cartLiveData;
    }

    public LiveData<CustomerDto> getSelectedCustomer() {
        return selectedCustomer;
    }

    public void setSelectedCustomer(CustomerDto customer) {
        selectedCustomer.setValue(customer);
        rotateRequestId();
    }

    public double getDiscountPercent() {
        return discountPercent;
    }

    public void setDiscountPercent(double discountPercent) {
        this.discountPercent = Math.max(0.0, Math.min(100.0, discountPercent));
        cartLiveData.setValue(cartLiveData.getValue());
    }

    private void rotateRequestId() {
        pendingRequestId = UUID.randomUUID().toString();
    }

    public String addProductToCart(ProductDto product) {
        if (product.quantity <= 0) {
            return "'" + product.name + "' is out of stock!";
        }
        List<CartItem> list = new ArrayList<>(cartLiveData.getValue() != null ? cartLiveData.getValue() : new ArrayList<>());
        for (int i = 0; i < list.size(); i++) {
            CartItem item = list.get(i);
            if (item.product.id == product.id) {
                if (item.quantity + 1 > product.quantity) {
                    return "Only " + product.quantity + " units available for '" + product.name + "'";
                }
                list.set(i, new CartItem(item.product, item.quantity + 1));
                cartLiveData.setValue(list);
                rotateRequestId();
                return null;
            }
        }
        list.add(new CartItem(product, 1));
        cartLiveData.setValue(list);
        rotateRequestId();
        return null;
    }

    public String updateQuantity(int productId, int delta) {
        List<CartItem> list = new ArrayList<>(cartLiveData.getValue() != null ? cartLiveData.getValue() : new ArrayList<>());
        for (int i = 0; i < list.size(); i++) {
            CartItem item = list.get(i);
            if (item.product.id == productId) {
                int newQty = item.quantity + delta;
                if (newQty <= 0) {
                    list.remove(i);
                } else if (newQty > item.product.quantity) {
                    return "Maximum available stock is " + item.product.quantity;
                } else {
                    list.set(i, new CartItem(item.product, newQty));
                }
                cartLiveData.setValue(list);
                rotateRequestId();
                return null;
            }
        }
        return null;
    }

    public void removeProduct(int productId) {
        List<CartItem> list = new ArrayList<>(cartLiveData.getValue() != null ? cartLiveData.getValue() : new ArrayList<>());
        list.removeIf(item -> item.product.id == productId);
        cartLiveData.setValue(list);
        rotateRequestId();
    }

    public void clearCart() {
        cartLiveData.setValue(new ArrayList<>());
        selectedCustomer.setValue(null);
        discountPercent = 0.0;
        rotateRequestId();
    }

    public LiveData<Resource<ProductDto>> lookupBarcode(String barcode) {
        return repository.getProductByBarcode(barcode);
    }

    public LiveData<Resource<List<ProductDto>>> searchProducts(String query) {
        return repository.getProducts(1, 30, query, null, null);
    }

    public LiveData<Resource<List<CustomerDto>>> getCustomers(String query) {
        return repository.getCustomers(query);
    }

    public LiveData<Resource<com.example.myapplication.data.model.ShopSettingsDto>> getShopSettings() {
        return repository.getSettings();
    }

    public LiveData<Resource<String>> uploadPaymentQr(android.graphics.Bitmap bitmap) {
        return repository.uploadPaymentQr(bitmap);
    }

    public LiveData<Integer> getPendingBillsCount() {
        return repository.getPendingBillsCount();
    }

    public LiveData<Resource<String>> syncPendingBills() {
        return repository.syncPendingBills();
    }

    public LiveData<Resource<BillDto>> submitBill(String paymentMethod, String paymentRef, Double paidAmount, double estimatedTotal) {
        CreateBillRequest req = new CreateBillRequest();
        req.clientRequestId = pendingRequestId;
        CustomerDto cust = selectedCustomer.getValue();
        req.customerId = cust != null ? cust.id : null;
        req.discountPercent = discountPercent;
        req.paymentMethod = paymentMethod;
        req.paidAmount = paidAmount;
        req.paymentReference = paymentRef;

        List<CreateBillRequest.ItemEntry> entries = new ArrayList<>();
        List<CartItem> current = cartLiveData.getValue();
        int itemCount = 0;
        if (current != null) {
            for (CartItem item : current) {
                CreateBillRequest.ItemEntry e = new CreateBillRequest.ItemEntry(item.product.id, item.quantity);
                e.serialNumber = item.product.serialNumber;
                entries.add(e);
                itemCount += item.quantity;
            }
        }
        req.items = entries;
        String summary = itemCount + " item(s) • " + paymentMethod;
        String custName = cust != null ? cust.name : "Walk-in";
        return repository.createBillOrQueueOffline(req, summary, custName, estimatedTotal);
    }
}
