package com.example.myapplication.ui.billing;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.example.myapplication.R;
import com.example.myapplication.data.model.CustomerDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.sync.ConnectionStatus;
import com.example.myapplication.data.sync.ConnectionStatusManager;
import com.example.myapplication.databinding.FragmentBillingBinding;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.Resource;
import java.util.List;

public class BillingFragment extends Fragment {
    private FragmentBillingBinding binding;
    private BillingViewModel viewModel;
    private CartAdapter adapter;
    private boolean isSubmitting = false;
    private com.example.myapplication.data.model.ShopSettingsDto cachedShopSettings;

    private final ActivityResultLauncher<String> qrPickerLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    try (java.io.InputStream is = requireContext().getContentResolver().openInputStream(uri)) {
                        android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(is);
                        if (bmp != null) {
                            viewModel.uploadPaymentQr(bmp).observe(getViewLifecycleOwner(), res -> {
                                if (res == null || res.status == Resource.Status.LOADING) return;
                                if (res.status == Resource.Status.SUCCESS && res.data != null) {
                                    if (cachedShopSettings == null) {
                                        cachedShopSettings = new com.example.myapplication.data.model.ShopSettingsDto();
                                    }
                                    cachedShopSettings.paymentQrUrl = res.data;
                                    renderOnlineQrInfo();
                                    Toast.makeText(requireContext(), "Payment QR uploaded!", Toast.LENGTH_SHORT).show();
                                } else {
                                    Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show();
                                }
                            });
                        }
                    } catch (Exception e) {
                        Toast.makeText(requireContext(), "Could not read QR image", Toast.LENGTH_SHORT).show();
                    }
                }
            });

    private final ActivityResultLauncher<Intent> scannerLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() == Activity.RESULT_OK && result.getData() != null) {
                    String barcode = result.getData().getStringExtra(BarcodeScannerActivity.EXTRA_BARCODE);
                    if (barcode != null && !barcode.isEmpty()) {
                        lookupAndAddBarcode(barcode);
                    }
                }
            });

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentBillingBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(requireActivity()).get(BillingViewModel.class);

        adapter = new CartAdapter(new CartAdapter.CartActionListener() {
            @Override
            public void onIncrease(int productId) {
                String err = viewModel.updateQuantity(productId, 1);
                if (err != null) showMessage(err);
            }

            @Override
            public void onDecrease(int productId) {
                viewModel.updateQuantity(productId, -1);
            }

            @Override
            public void onRemove(int productId) {
                viewModel.removeProduct(productId);
            }
        });

        binding.rvCart.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvCart.setAdapter(adapter);

        binding.btnScanBarcode.setOnClickListener(v ->
                scannerLauncher.launch(new Intent(requireContext(), BarcodeScannerActivity.class)));

        binding.btnLookupBarcode.setOnClickListener(v -> {
            String query = binding.etBarcodeInput.getText() != null
                    ? binding.etBarcodeInput.getText().toString().trim() : "";
            if (query.isEmpty()) {
                showMessage("Type a product name or barcode, or tap Scan Barcode");
                return;
            }
            if (query.matches("\\d{6,}")) {
                lookupAndAddBarcode(query);
            } else {
                searchAndShowSuggestions(query, true);
            }
        });

        binding.etBarcodeInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                String q = s != null ? s.toString().trim() : "";
                if (q.length() >= 2 && !q.matches("\\d{8,}")) {
                    searchAndShowSuggestions(q, false);
                } else {
                    binding.layoutSearchResults.removeAllViews();
                    binding.layoutSearchResults.setVisibility(View.GONE);
                }
            }
        });

        binding.etBarcodeInput.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                binding.btnLookupBarcode.performClick();
                return true;
            }
            return false;
        });

        binding.etCashReceived.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                updateCashChangeText();
            }
        });

        binding.btnBrowseProducts.setOnClickListener(v -> openProductPickerDialog());

        binding.btnClearCart.setOnClickListener(v -> {
            new AlertDialog.Builder(requireContext())
                    .setTitle("Reset Bill?")
                    .setMessage("Remove all products and reset discount, customer, and payment options?")
                    .setPositiveButton("Reset Bill", (d, w) -> {
                        viewModel.clearCart();
                        binding.etDiscountPercent.setText("0");
                        binding.etPaymentRef.setText("");
                        binding.etCashReceived.setText("");
                        binding.chipCash.setChecked(true);
                        Toast.makeText(requireContext(), "Bill reset", Toast.LENGTH_SHORT).show();
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });

        binding.btnSelectCustomer.setOnClickListener(v -> openCustomerPickerDialog());

        binding.etDiscountPercent.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override
            public void afterTextChanged(Editable s) {
                double pct = 0.0;
                try {
                    if (s != null && !s.toString().trim().isEmpty()) {
                        pct = Double.parseDouble(s.toString().trim());
                    }
                } catch (NumberFormatException ignored) {}
                viewModel.setDiscountPercent(pct);
            }
        });

        binding.chipGroupPayment.setOnCheckedStateChangeListener((group, checkedIds) -> {
            boolean isCash = checkedIds.contains(R.id.chipCash);
            boolean isOnline = checkedIds.contains(R.id.chipOnline);
            boolean isCredit = checkedIds.contains(R.id.chipCredit);
            binding.layoutOnlinePayment.setVisibility(isOnline ? View.VISIBLE : View.GONE);
            binding.layoutCashChange.setVisibility(isCash ? View.VISIBLE : View.GONE);
            binding.tilPaidNow.setVisibility(isCredit ? View.GONE : View.VISIBLE);
            if (isOnline) {
                loadShopQrSettings();
            }
        });

        binding.tvBillingSyncStatus.setOnClickListener(v -> syncQueuedBills());
        ConnectionStatusManager.getInstance().getStatus().observe(getViewLifecycleOwner(), this::renderBillingSyncBanner);
        refreshBillingSyncBanner();

        boolean isAdmin = new com.example.myapplication.util.SessionManager(requireContext()).isAdmin();
        binding.btnUploadBillQr.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        binding.btnUploadBillQr.setOnClickListener(v -> qrPickerLauncher.launch("image/*"));
        binding.btnShowFullQr.setOnClickListener(v -> showZoomedQrDialog());
        binding.ivOnlineQr.setOnClickListener(v -> showZoomedQrDialog());

        loadShopQrSettings();

        binding.btnGenerateBill.setOnClickListener(v -> completeBill());

        viewModel.getCart().observe(getViewLifecycleOwner(), items -> {
            adapter.submitList(items);
            int count = items != null ? items.size() : 0;
            binding.tvCartHeading.setText("Cart Items (" + count + ")");
            binding.tvEmptyCart.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
            updateTotalsPreview(items);
        });

        viewModel.getSelectedCustomer().observe(getViewLifecycleOwner(), customer ->
                binding.tvSelectedCustomer.setText(
                        customer != null ? "Customer: " + customer.name + " (" + customer.phone + ")"
                                : "Customer: Walk-in Customer"
                ));
    }

    private double lastPayableTotal = 0.0;

    private void searchAndShowSuggestions(String query, boolean autoPickIfSingle) {
        viewModel.searchProducts(query).observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING || binding == null) return;
            List<ProductDto> list = res.data;
            binding.layoutSearchResults.removeAllViews();
            if (list == null || list.isEmpty()) {
                binding.layoutSearchResults.setVisibility(View.GONE);
                if (autoPickIfSingle) {
                    showAlert("No Match", "No product found matching '" + query + "'.");
                }
                return;
            }
            if (autoPickIfSingle && list.size() == 1) {
                ProductDto only = list.get(0);
                String err = viewModel.addProductToCart(only);
                if (err != null) showAlert("Stock Notice", err);
                else {
                    binding.etBarcodeInput.setText("");
                    Toast.makeText(requireContext(), "Added: " + only.name, Toast.LENGTH_SHORT).show();
                }
                binding.layoutSearchResults.setVisibility(View.GONE);
                return;
            }
            binding.layoutSearchResults.setVisibility(View.VISIBLE);
            int limit = Math.min(5, list.size());
            for (int i = 0; i < limit; i++) {
                ProductDto p = list.get(i);
                com.google.android.material.button.MaterialButton btn =
                        new com.google.android.material.button.MaterialButton(
                                requireContext(), null, com.google.android.material.R.attr.materialButtonOutlinedStyle);
                btn.setText("+ " + p.name + "  •  " + CurrencyUtils.format(p.sellingPrice) + " (Stock: " + p.quantity + ")");
                btn.setAllCaps(false);
                btn.setTextAlignment(View.TEXT_ALIGNMENT_VIEW_START);
                btn.setOnClickListener(v -> {
                    String err = viewModel.addProductToCart(p);
                    if (err != null) showAlert("Stock Notice", err);
                    else {
                        binding.etBarcodeInput.setText("");
                        binding.layoutSearchResults.setVisibility(View.GONE);
                        Toast.makeText(requireContext(), "Added: " + p.name, Toast.LENGTH_SHORT).show();
                    }
                });
                binding.layoutSearchResults.addView(btn);
            }
        });
    }

    private void updateCashChangeText() {
        if (binding == null) return;
        double received = 0.0;
        try {
            String txt = binding.etCashReceived.getText() != null
                    ? binding.etCashReceived.getText().toString().trim() : "";
            if (!txt.isEmpty()) received = Double.parseDouble(txt);
        } catch (NumberFormatException ignored) {}
        double change = Math.max(0.0, received - lastPayableTotal);
        binding.tvChangeReturn.setText("Change: " + CurrencyUtils.format(change));
    }

    private void lookupAndAddBarcode(String barcode) {
        viewModel.lookupBarcode(barcode).observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            if (res.status == Resource.Status.SUCCESS && res.data != null) {
                binding.etBarcodeInput.setText("");
                String err = viewModel.addProductToCart(res.data);
                if (err != null) {
                    showAlert("Stock Notice", err);
                } else {
                    Toast.makeText(requireContext(),
                            "Added: " + res.data.name + " (" + CurrencyUtils.format(res.data.sellingPrice) + ")",
                            Toast.LENGTH_SHORT).show();
                }
            } else {
                showAlert("Product Not Found",
                        res.message != null ? res.message : "No product matches barcode '" + barcode + "'.");
            }
        });
    }

    private void openProductPickerDialog() {
        viewModel.searchProducts("").observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            List<ProductDto> products = res.data;
            if (products == null || products.isEmpty()) {
                showAlert("No Products Yet", res.message != null ? res.message : "No electrical products have been added yet. Open the Products tab and tap '+ Add Product' to add your items.");
                return;
            }
            String[] labels = new String[products.size()];
            for (int i = 0; i < products.size(); i++) {
                ProductDto p = products.get(i);
                labels[i] = p.name + " — " + CurrencyUtils.format(p.sellingPrice)
                        + " (Stock: " + p.quantity + ")";
            }
            new AlertDialog.Builder(requireContext())
                    .setTitle("Select Product to Add")
                    .setItems(labels, (d, which) -> {
                        ProductDto chosen = products.get(which);
                        String err = viewModel.addProductToCart(chosen);
                        if (err != null) showAlert("Stock Notice", err);
                    })
                    .setNegativeButton("Close", null)
                    .show();
        });
    }

    private void openCustomerPickerDialog() {
        viewModel.getCustomers("").observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            List<CustomerDto> customers = res.data;
            int size = (customers != null ? customers.size() : 0) + 1;
            String[] names = new String[size];
            names[0] = "Walk-in Customer (No customer record)";
            if (customers != null) {
                for (int i = 0; i < customers.size(); i++) {
                    names[i + 1] = customers.get(i).name + " (" + customers.get(i).phone + ")";
                }
            }
            new AlertDialog.Builder(requireContext())
                    .setTitle("Select Customer")
                    .setItems(names, (d, which) -> {
                        if (which == 0) {
                            viewModel.setSelectedCustomer(null);
                        } else if (customers != null) {
                            viewModel.setSelectedCustomer(customers.get(which - 1));
                        }
                    })
                    .setNegativeButton("Cancel", null)
                    .show();
        });
    }

    private void updateTotalsPreview(List<BillingViewModel.CartItem> items) {
        double subtotal = 0.0;
        if (items != null) {
            for (BillingViewModel.CartItem item : items) {
                subtotal += item.product.sellingPrice * item.quantity;
            }
        }
        double discPct = viewModel.getDiscountPercent();
        double discount = subtotal * (discPct / 100.0);
        double gst = 0.0;
        if (items != null && subtotal > 0) {
            for (BillingViewModel.CartItem item : items) {
                double lineSub = item.product.sellingPrice * item.quantity;
                double lineDisc = lineSub * (discPct / 100.0);
                double taxable = lineSub - lineDisc;
                gst += taxable * (item.product.gstPercent / 100.0);
            }
        }
        double total = subtotal - discount + gst;
        lastPayableTotal = total;

        binding.tvSubtotal.setText(CurrencyUtils.format(subtotal));
        binding.tvDiscount.setText("- " + CurrencyUtils.format(discount));
        binding.tvGst.setText(CurrencyUtils.format(gst));
        binding.tvPayableTotal.setText(CurrencyUtils.format(total));
        updateCashChangeText();
    }

    private void loadShopQrSettings() {
        viewModel.getShopSettings().observe(getViewLifecycleOwner(), res -> {
            if (res != null && res.data != null) {
                cachedShopSettings = res.data;
                renderOnlineQrInfo();
            }
        });
    }

    private void renderOnlineQrInfo() {
        if (binding == null) return;
        String qrUrl = cachedShopSettings != null ? cachedShopSettings.paymentQrUrl : null;
        String upi = cachedShopSettings != null ? cachedShopSettings.upiId : null;

        if (qrUrl != null && !qrUrl.isEmpty()) {
            binding.ivOnlineQr.setPadding(0, 0, 0, 0);
            com.example.myapplication.util.ImageLoader.loadProductImage(requireContext(), binding.ivOnlineQr, qrUrl);
            binding.tvOnlineUpiInfo.setText(
                    (upi != null && !upi.isEmpty())
                            ? "UPI ID: " + upi + "\nTap QR to show customer"
                            : "Payment QR ready.\nTap QR to show customer"
            );
        } else {
            binding.ivOnlineQr.setImageResource(R.drawable.ic_qr_scanner);
            binding.tvOnlineUpiInfo.setText(
                    (upi != null && !upi.isEmpty())
                            ? "UPI ID: " + upi + "\nUpload QR image for quick scan"
                            : "No QR scanner image uploaded yet.\nTap 'Upload QR' to add your shop QR."
            );
        }
    }

    private void showZoomedQrDialog() {
        String qrUrl = cachedShopSettings != null ? cachedShopSettings.paymentQrUrl : null;
        String upi = cachedShopSettings != null ? cachedShopSettings.upiId : null;
        if ((qrUrl == null || qrUrl.isEmpty()) && (upi == null || upi.isEmpty())) {
            showAlert("No Payment QR", "Please upload your shop's payment QR scanner image first (tap 'Upload QR' or configure in Settings).");
            return;
        }
        android.widget.LinearLayout box = new android.widget.LinearLayout(requireContext());
        box.setOrientation(android.widget.LinearLayout.VERTICAL);
        box.setGravity(android.view.Gravity.CENTER_HORIZONTAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        android.widget.TextView tvAmt = new android.widget.TextView(requireContext());
        tvAmt.setText("Pay Amount: " + CurrencyUtils.format(lastPayableTotal));
        tvAmt.setTextSize(22f);
        tvAmt.setTextColor(requireContext().getColor(R.color.rp_primary));
        tvAmt.setGravity(android.view.Gravity.CENTER);
        box.addView(tvAmt);

        if (qrUrl != null && !qrUrl.isEmpty()) {
            android.widget.ImageView iv = new android.widget.ImageView(requireContext());
            int size = (int) (260 * getResources().getDisplayMetrics().density);
            iv.setLayoutParams(new android.widget.LinearLayout.LayoutParams(size, size));
            iv.setPadding(0, pad / 2, 0, pad / 2);
            com.example.myapplication.util.ImageLoader.loadProductImage(requireContext(), iv, qrUrl);
            box.addView(iv);
        }

        if (upi != null && !upi.isEmpty()) {
            android.widget.TextView tvUpi = new android.widget.TextView(requireContext());
            tvUpi.setText("UPI ID: " + upi);
            tvUpi.setTextSize(16f);
            tvUpi.setGravity(android.view.Gravity.CENTER);
            box.addView(tvUpi);
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Scan & Pay Online")
                .setView(box)
                .setPositiveButton("Done", null)
                .show();
    }

    private String getSelectedPaymentMethod() {
        int id = binding.chipGroupPayment.getCheckedChipId();
        if (id == R.id.chipOnline) return "ONLINE";
        if (id == R.id.chipCredit) return "CREDIT";
        return "CASH";
    }

    private void refreshBillingSyncBanner() {
        if (binding == null) return;
        ConnectionStatusManager.getInstance().refreshPendingCountAsync(requireContext());
    }

    private void renderBillingSyncBanner(ConnectionStatus status) {
        if (binding == null || status == null) return;
        switch (status.state) {
            case SYNCHRONIZING:
                binding.tvBillingSyncStatus.setBackgroundResource(R.drawable.bg_badge_amber);
                binding.tvBillingSyncStatus.setTextColor(requireContext().getColor(R.color.rp_warning));
                binding.tvBillingSyncStatus.setText("Synchronizing queued bills...");
                break;
            case OFFLINE:
                binding.tvBillingSyncStatus.setBackgroundResource(R.drawable.bg_badge_error);
                binding.tvBillingSyncStatus.setTextColor(requireContext().getColor(R.color.rp_error));
                binding.tvBillingSyncStatus.setText("Offline • Bills save locally (" + status.pendingCount + " pending)");
                break;
            case CONNECTION_ERROR:
                binding.tvBillingSyncStatus.setBackgroundResource(R.drawable.bg_badge_error);
                binding.tvBillingSyncStatus.setTextColor(requireContext().getColor(R.color.rp_error));
                binding.tvBillingSyncStatus.setText("Connection Error • Bills queue safely (" + status.pendingCount + " pending)");
                break;
            case CONNECTED:
            default:
                if (status.pendingCount > 0) {
                    binding.tvBillingSyncStatus.setBackgroundResource(R.drawable.bg_badge_amber);
                    binding.tvBillingSyncStatus.setTextColor(requireContext().getColor(R.color.rp_warning));
                    binding.tvBillingSyncStatus.setText("Connected • " + status.pendingCount + " pending • Tap to Sync");
                } else {
                    binding.tvBillingSyncStatus.setBackgroundResource(R.drawable.bg_badge_success);
                    binding.tvBillingSyncStatus.setTextColor(requireContext().getColor(R.color.rp_success));
                    binding.tvBillingSyncStatus.setText("Connected • Cloud Billing Active");
                }
                break;
        }
    }

    private void syncQueuedBills() {
        viewModel.syncPendingBills().observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            Toast.makeText(requireContext(), res.data != null ? res.data : res.message, Toast.LENGTH_SHORT).show();
            refreshBillingSyncBanner();
        });
    }

    private String getOnlineModeLabel() {
        int id = binding.chipGroupOnlineType.getCheckedChipId();
        if (id == R.id.chipOnlineTransfer) return "Bank Transfer";
        if (id == R.id.chipOnlineCard) return "Card / Other";
        return "QR Scanner";
    }

    private void completeBill() {
        if (isSubmitting) return;
        List<BillingViewModel.CartItem> items = viewModel.getCart().getValue();
        if (items == null || items.isEmpty()) {
            showAlert("Empty Cart", "Please scan or add at least one product before generating a bill.");
            return;
        }

        String method = getSelectedPaymentMethod();
        String ref = binding.etPaymentRef.getText() != null ? binding.etPaymentRef.getText().toString().trim() : "";
        if ("ONLINE".equals(method)) {
            String modeLabel = getOnlineModeLabel();
            ref = ref.isEmpty() ? modeLabel : (modeLabel + " | " + ref);
        } else if (ref.isEmpty()) {
            ref = null;
        }

        Double paidAmount = null;
        if ("CREDIT".equals(method)) {
            if (viewModel.getSelectedCustomer().getValue() == null) {
                showAlert("Select Customer", "Please select a customer first when creating a Credit / Udhar bill.");
                return;
            }
            paidAmount = 0.0;
        } else if (binding.etPaidAmount.getText() != null && !binding.etPaidAmount.getText().toString().trim().isEmpty()) {
            try {
                paidAmount = Double.parseDouble(binding.etPaidAmount.getText().toString().trim());
                if (paidAmount < lastPayableTotal && viewModel.getSelectedCustomer().getValue() == null) {
                    showAlert("Select Customer", "Please select a customer to record a partial payment with balance due.");
                    return;
                }
            } catch (NumberFormatException ignored) {}
        }

        isSubmitting = true;
        binding.btnGenerateBill.setEnabled(false);
        binding.progressBill.setVisibility(View.VISIBLE);

        viewModel.submitBill(method, ref, paidAmount, lastPayableTotal).observe(getViewLifecycleOwner(), res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            isSubmitting = false;
            binding.btnGenerateBill.setEnabled(true);
            binding.progressBill.setVisibility(View.GONE);

            if (res.status == Resource.Status.SUCCESS && res.data != null) {
                Toast.makeText(requireContext(), "Bill " + res.data.invoiceNumber + " saved to cloud!", Toast.LENGTH_SHORT).show();
                viewModel.clearCart();
                binding.etDiscountPercent.setText("0");
                binding.etPaymentRef.setText("");
                binding.etCashReceived.setText("");
                binding.etPaidAmount.setText("");
                Intent intent = new Intent(requireContext(), InvoiceActivity.class);
                intent.putExtra(InvoiceActivity.EXTRA_BILL_ID, res.data.id);
                startActivity(intent);
            } else if (res.message != null && res.message.startsWith("OFFLINE_QUEUED:")) {
                viewModel.clearCart();
                binding.etDiscountPercent.setText("0");
                binding.etPaymentRef.setText("");
                binding.etCashReceived.setText("");
                binding.etPaidAmount.setText("");
                refreshBillingSyncBanner();
                showAlert("Saved Offline (Pending Sync)", res.message.replace("OFFLINE_QUEUED:", "").trim());
            } else {
                showAlert("Billing Error", res.message != null ? res.message : "Failed to complete bill.");
            }
        });
    }

    private void showMessage(String msg) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_SHORT).show();
    }

    private void showAlert(String title, String message) {
        new AlertDialog.Builder(requireContext())
                .setTitle(title)
                .setMessage(message)
                .setPositiveButton("OK", null)
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
