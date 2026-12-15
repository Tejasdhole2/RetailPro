package com.example.myapplication.ui.products;

import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.Fragment;
import androidx.lifecycle.ViewModelProvider;
import androidx.recyclerview.widget.LinearLayoutManager;
import com.example.myapplication.data.model.CategoryDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.model.SupplierDto;
import com.example.myapplication.databinding.DialogProductFormBinding;
import com.example.myapplication.databinding.FragmentProductsBinding;
import com.example.myapplication.util.BarcodeUtils;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.ImageLoader;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.chip.Chip;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ProductsFragment extends Fragment {
    private FragmentProductsBinding binding;
    private ProductsViewModel viewModel;
    private ProductAdapter adapter;
    private final List<CategoryDto> categories = new ArrayList<>();
    private final List<SupplierDto> suppliers = new ArrayList<>();
    private Integer selectedCategoryId = null;
    private String selectedSortBy = "name_asc";
    private String selectedStockFilter = null;

    private Bitmap pendingImageBitmap = null;
    private ImageView activePreviewImageView = null;
    private Uri pendingCameraOutputUri = null;

    private final ActivityResultLauncher<String> galleryLauncher =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) {
                    handlePickedUri(uri);
                }
            });

    private final ActivityResultLauncher<Uri> takePictureLauncher =
            registerForActivityResult(new ActivityResultContracts.TakePicture(), success -> {
                if (Boolean.TRUE.equals(success) && pendingCameraOutputUri != null) {
                    handlePickedUri(pendingCameraOutputUri);
                }
            });

    private final ActivityResultLauncher<String> cameraPermissionLauncher =
            registerForActivityResult(new ActivityResultContracts.RequestPermission(), granted -> {
                if (granted) {
                    launchCameraCapture();
                } else {
                    Toast.makeText(requireContext(), "Camera permission is required to take a product photo.", Toast.LENGTH_LONG).show();
                }
            });

    private void launchCameraWithPermissionCheck() {
        if (androidx.core.content.ContextCompat.checkSelfPermission(
                requireContext(), android.Manifest.permission.CAMERA)
                == android.content.pm.PackageManager.PERMISSION_GRANTED) {
            launchCameraCapture();
        } else {
            cameraPermissionLauncher.launch(android.Manifest.permission.CAMERA);
        }
    }

    private void launchCameraCapture() {
        try {
            java.io.File dir = new java.io.File(requireContext().getCacheDir(), "exports");
            if (!dir.exists()) dir.mkdirs();
            java.io.File outFile = new java.io.File(dir, "prod_cam_" + System.currentTimeMillis() + ".jpg");
            pendingCameraOutputUri = androidx.core.content.FileProvider.getUriForFile(
                    requireContext(),
                    requireContext().getPackageName() + ".fileprovider",
                    outFile
            );
            takePictureLauncher.launch(pendingCameraOutputUri);
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Camera unavailable: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentProductsBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        viewModel = new ViewModelProvider(this).get(ProductsViewModel.class);
        SessionManager session = new SessionManager(requireContext());
        boolean isAdmin = session.isAdmin();

        binding.fabAddProduct.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        binding.fabAddProduct.setOnClickListener(v -> showProductDialog(null));

        adapter = new ProductAdapter(isAdmin, new ProductAdapter.ProductListener() {
            @Override
            public void onViewBarcode(ProductDto product) {
                showBarcodeDialog(product);
            }

            @Override
            public void onEdit(ProductDto product) {
                showProductDialog(product);
            }

            @Override
            public void onDelete(ProductDto product) {
                confirmDelete(product);
            }

            @Override
            public void onQuickAddStock(ProductDto product) {
                showQuickAddStockDialog(product);
            }
        });

        binding.rvProducts.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvProducts.setAdapter(adapter);

        binding.swipeProducts.setOnRefreshListener(this::loadProducts);
        binding.btnSearchProducts.setOnClickListener(v -> loadProducts());
        binding.etSearchProducts.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_SEARCH) {
                loadProducts();
                return true;
            }
            return false;
        });

        setupFiltersAndSorting();
        loadCategoriesAndSuppliers();
        loadProducts();
    }

    private void setupFiltersAndSorting() {
        String[] stockLabels = {"All Stock", "In Stock", "Low Stock", "Out of Stock"};
        final String[] stockValues = {null, "IN_STOCK", "LOW_STOCK", "OUT_OF_STOCK"};
        binding.spStockFilter.setAdapter(new ArrayAdapter<>(
                requireContext(), android.R.layout.simple_spinner_dropdown_item, stockLabels));
        binding.spStockFilter.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            boolean first = true;
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                selectedStockFilter = stockValues[pos];
                if (first) { first = false; return; }
                loadProducts();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });

        String[] sortLabels = {"Sort: Name A-Z", "Price: Low -> High", "Price: High -> Low", "Stock: Low -> High"};
        final String[] sortValues = {"name_asc", "price_asc", "price_desc", "stock_asc"};
        binding.spSortProducts.setAdapter(new ArrayAdapter<>(
                requireContext(), android.R.layout.simple_spinner_dropdown_item, sortLabels));
        binding.spSortProducts.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            boolean first = true;
            @Override public void onItemSelected(android.widget.AdapterView<?> p, View v, int pos, long id) {
                selectedSortBy = sortValues[pos];
                if (first) { first = false; return; }
                loadProducts();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> p) {}
        });
    }

    private void handlePickedUri(Uri uri) {
        try (InputStream is = requireContext().getContentResolver().openInputStream(uri)) {
            Bitmap bmp = BitmapFactory.decodeStream(is);
            if (bmp != null) {
                pendingImageBitmap = bmp;
                showBitmapPreview(bmp);
            }
        } catch (Exception e) {
            Toast.makeText(requireContext(), "Could not load selected image", Toast.LENGTH_SHORT).show();
        }
    }

    private void showBitmapPreview(Bitmap bmp) {
        if (activePreviewImageView != null) {
            activePreviewImageView.setImageTintList(null);
            activePreviewImageView.setPadding(0, 0, 0, 0);
            activePreviewImageView.setScaleType(ImageView.ScaleType.CENTER_CROP);
            activePreviewImageView.setImageBitmap(bmp);
        }
    }

    private void loadCategoriesAndSuppliers() {
        viewModel.loadCategories().observe(getViewLifecycleOwner(), res -> {
            if (res != null && res.status == Resource.Status.SUCCESS && res.data != null) {
                categories.clear();
                categories.addAll(res.data);
                buildCategoryChips();
            }
        });
        viewModel.loadSuppliers().observe(getViewLifecycleOwner(), res -> {
            if (res != null && res.status == Resource.Status.SUCCESS && res.data != null) {
                suppliers.clear();
                suppliers.addAll(res.data);
            }
        });
    }

    private void buildCategoryChips() {
        binding.chipGroupCategories.removeAllViews();
        Chip allChip = new Chip(requireContext());
        allChip.setText("All");
        allChip.setCheckable(true);
        allChip.setChecked(selectedCategoryId == null);
        allChip.setOnClickListener(v -> {
            selectedCategoryId = null;
            loadProducts();
        });
        binding.chipGroupCategories.addView(allChip);

        for (CategoryDto cat : categories) {
            Chip chip = new Chip(requireContext());
            chip.setText(cat.name);
            chip.setCheckable(true);
            chip.setChecked(selectedCategoryId != null && selectedCategoryId == cat.id);
            chip.setOnClickListener(v -> {
                selectedCategoryId = cat.id;
                loadProducts();
            });
            binding.chipGroupCategories.addView(chip);
        }
    }

    private void loadProducts() {
        String search = binding.etSearchProducts.getText() != null
                ? binding.etSearchProducts.getText().toString().trim() : "";

        viewModel.loadProducts(1, search, selectedCategoryId, selectedSortBy, selectedStockFilter)
                .observe(getViewLifecycleOwner(), res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeProducts.setRefreshing(true);
            } else {
                binding.swipeProducts.setRefreshing(false);
                List<ProductDto> list = res.data;
                adapter.submitList(list);
                binding.tvEmptyProducts.setVisibility(
                        (list == null || list.isEmpty()) ? View.VISIBLE : View.GONE);
                if (res.status == Resource.Status.ERROR && res.message != null) {
                    binding.tvProductStatus.setText(
                            com.example.myapplication.data.remote.ApiErrorClassifier.stripPrefix(res.message));
                    binding.tvProductStatus.setVisibility(View.VISIBLE);
                } else {
                    binding.tvProductStatus.setVisibility(View.GONE);
                }
            }
        });
    }

    private void showBarcodeDialog(ProductDto p) {
        Bitmap bmp = BarcodeUtils.generateBarcodeBitmap(p.barcode, 640, 220);
        LinearLayout container = new LinearLayout(requireContext());
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (20 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad, pad, pad);

        TextView tvTitle = new TextView(requireContext());
        tvTitle.setText(p.name + "\nPrice: " + CurrencyUtils.format(p.sellingPrice));
        tvTitle.setTextSize(17f);
        container.addView(tvTitle);

        if (bmp != null) {
            ImageView iv = new ImageView(requireContext());
            iv.setImageBitmap(bmp);
            iv.setContentDescription("Barcode label for " + p.name);
            iv.setPadding(0, 24, 0, 8);
            container.addView(iv);
        }

        new AlertDialog.Builder(requireContext())
                .setTitle("Product Barcode Label")
                .setView(container)
                .setPositiveButton("Print Label", (d, w) -> {
                    if (bmp != null) {
                        BarcodeUtils.printBarcodeLabel(
                                requireContext(),
                                p.name,
                                CurrencyUtils.format(p.sellingPrice),
                                bmp
                        );
                    }
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void showProductDialog(@Nullable ProductDto existing) {
        pendingImageBitmap = null;
        DialogProductFormBinding form = DialogProductFormBinding.inflate(getLayoutInflater());
        activePreviewImageView = form.ivProductPreview;

        form.btnPickGallery.setOnClickListener(v -> galleryLauncher.launch("image/*"));
        form.btnTakePhoto.setOnClickListener(v -> launchCameraWithPermissionCheck());

        List<String> catNames = new ArrayList<>();
        catNames.add("No Category");
        int catSel = 0;
        for (int i = 0; i < categories.size(); i++) {
            catNames.add(categories.get(i).name);
            if (existing != null && existing.categoryId != null && existing.categoryId == categories.get(i).id) {
                catSel = i + 1;
            }
        }
        form.spCategory.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, catNames));
        form.spCategory.setSelection(catSel);

        List<String> supNames = new ArrayList<>();
        supNames.add("No Supplier");
        int supSel = 0;
        for (int i = 0; i < suppliers.size(); i++) {
            supNames.add(suppliers.get(i).name);
            if (existing != null && existing.supplierId != null && existing.supplierId == suppliers.get(i).id) {
                supSel = i + 1;
            }
        }
        form.spSupplier.setAdapter(new ArrayAdapter<>(requireContext(), android.R.layout.simple_spinner_dropdown_item, supNames));
        form.spSupplier.setSelection(supSel);

        if (existing != null) {
            form.etName.setText(existing.name);
            form.etBarcode.setText(existing.barcode);
            form.etPurchasePrice.setText(String.valueOf(existing.purchasePrice));
            form.etSellingPrice.setText(String.valueOf(existing.sellingPrice));
            form.etGst.setText(String.valueOf(existing.gstPercent));
            form.etQuantity.setText(String.valueOf(existing.quantity));
            form.etQuantity.setEnabled(true);
            form.tilAddStock.setVisibility(View.VISIBLE);
            form.tilAddStock.setHelperText("Current stock: " + existing.quantity + " — enter extra qty to add or edit Stock Qty above");
            form.etAddStock.addTextChangedListener(new android.text.TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
                @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
                @Override public void afterTextChanged(android.text.Editable s) {
                    int add = parseInt(s != null ? s.toString().trim() : "", 0);
                    if (add > 0) {
                        form.tilAddStock.setHelperText("New stock will be: " + existing.quantity + " + " + add + " = " + (existing.quantity + add));
                    } else {
                        form.tilAddStock.setHelperText("Current stock: " + existing.quantity + " — enter extra qty to add or edit Stock Qty above");
                    }
                }
            });
            form.etThreshold.setText(String.valueOf(existing.lowStockThreshold));
            form.etUnit.setText(existing.unit);
            if (existing.brand != null) form.etBrand.setText(existing.brand);
            if (existing.modelNumber != null) form.etModelNumber.setText(existing.modelNumber);
            if (existing.voltage != null) form.etVoltage.setText(existing.voltage);
            if (existing.wattage != null) form.etWattage.setText(existing.wattage);
            if (existing.productType != null) form.etProductType.setText(existing.productType);
            if (existing.description != null) form.etDescription.setText(existing.description);
            form.etWarrantyMonths.setText(String.valueOf(existing.warrantyMonths));
            if (existing.serialNumber != null) form.etSerialNumber.setText(existing.serialNumber);
            form.layoutAdvancedFields.setVisibility(View.VISIBLE);
            form.btnToggleMore.setText("Hide Extra Details");
            if (existing.imageUrl != null && !existing.imageUrl.isEmpty()) {
                form.ivProductPreview.setImageTintList(null);
                form.ivProductPreview.setPadding(0, 0, 0, 0);
                ImageLoader.loadProductImage(requireContext(), form.ivProductPreview, existing.imageUrl);
            }
        }

        form.btnToggleMore.setOnClickListener(v -> {
            boolean show = form.layoutAdvancedFields.getVisibility() != View.VISIBLE;
            form.layoutAdvancedFields.setVisibility(show ? View.VISIBLE : View.GONE);
            form.btnToggleMore.setText(show
                    ? "Hide Extra Details"
                    : "+ More Details (Barcode, Cost, GST, Category)");
        });

        AlertDialog dialog = new AlertDialog.Builder(requireContext())
                .setTitle(existing == null ? "Add Electrical Product" : "Edit Product")
                .setView(form.getRoot())
                .setPositiveButton(existing == null ? "Save Product" : "Update", null)
                .setNegativeButton("Cancel", null)
                .create();

        dialog.setOnDismissListener(d -> activePreviewImageView = null);

        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(btn -> {
            String name = textOf(form.etName);
            String ppStr = textOf(form.etPurchasePrice);
            String spStr = textOf(form.etSellingPrice);
            if (name.isEmpty() || spStr.isEmpty()) {
                Toast.makeText(requireContext(), "Product name and selling price are required", Toast.LENGTH_SHORT).show();
                return;
            }

            Map<String, Object> body = new HashMap<>();
            body.put("name", name);
            String bc = textOf(form.etBarcode);
            if (!bc.isEmpty()) body.put("barcode", bc);
            body.put("purchase_price", parseDouble(ppStr, 0));
            body.put("selling_price", parseDouble(spStr, 0));
            body.put("gst_percent", parseDouble(textOf(form.etGst), 18));
            body.put("low_stock_threshold", parseInt(textOf(form.etThreshold), 5));
            body.put("unit", textOf(form.etUnit).isEmpty() ? "pcs" : textOf(form.etUnit));
            body.put("brand", textOf(form.etBrand));
            body.put("model_number", textOf(form.etModelNumber));
            body.put("voltage", textOf(form.etVoltage));
            body.put("wattage", textOf(form.etWattage));
            body.put("product_type", textOf(form.etProductType));
            body.put("description", textOf(form.etDescription));
            body.put("warranty_months", parseInt(textOf(form.etWarrantyMonths), 0));
            body.put("serial_number", textOf(form.etSerialNumber));

            int cIdx = form.spCategory.getSelectedItemPosition();
            body.put("category_id", cIdx > 0 ? categories.get(cIdx - 1).id : null);
            int sIdx = form.spSupplier.getSelectedItemPosition();
            body.put("supplier_id", sIdx > 0 ? suppliers.get(sIdx - 1).id : null);
            if (existing == null) {
                body.put("quantity", Math.max(0, parseInt(textOf(form.etQuantity), 0)));
            } else {
                if (existing.imageUrl != null) {
                    body.put("image_url", existing.imageUrl);
                }
                int addQty = parseInt(textOf(form.etAddStock), 0);
                if (addQty > 0) {
                    body.put("add_stock", addQty);
                } else {
                    int editedQty = Math.max(0, parseInt(textOf(form.etQuantity), existing.quantity));
                    if (editedQty != existing.quantity) {
                        body.put("quantity", editedQty);
                    }
                }
            }

            btn.setEnabled(false);
            if (pendingImageBitmap != null) {
                viewModel.uploadImage(pendingImageBitmap).observe(getViewLifecycleOwner(), imgRes -> {
                    if (imgRes == null || imgRes.status == Resource.Status.LOADING) return;
                    if (imgRes.status == Resource.Status.SUCCESS && imgRes.data != null) {
                        body.put("image_url", imgRes.data);
                        saveOrUpdateProduct(existing, body, dialog, btn);
                    } else {
                        btn.setEnabled(true);
                        Toast.makeText(requireContext(),
                                imgRes.message != null ? imgRes.message : "Image upload failed",
                                Toast.LENGTH_LONG).show();
                    }
                });
            } else {
                saveOrUpdateProduct(existing, body, dialog, btn);
            }
        }));
        dialog.show();
    }

    private void saveOrUpdateProduct(@Nullable ProductDto existing, Map<String, Object> body, AlertDialog dialog, View btn) {
        if (existing == null) {
            viewModel.createProduct(body).observe(getViewLifecycleOwner(), res -> {
                if (res == null || res.status == Resource.Status.LOADING) return;
                btn.setEnabled(true);
                if (res.status == Resource.Status.SUCCESS) {
                    dialog.dismiss();
                    Toast.makeText(requireContext(), "Product added!", Toast.LENGTH_SHORT).show();
                    loadProducts();
                } else if (res.message != null && res.message.startsWith("OFFLINE_QUEUED:")) {
                    dialog.dismiss();
                    Toast.makeText(requireContext(), res.message.replace("OFFLINE_QUEUED:", "").trim(), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show();
                }
            });
        } else {
            viewModel.updateProduct(existing.id, body).observe(getViewLifecycleOwner(), res -> {
                if (res == null || res.status == Resource.Status.LOADING) return;
                btn.setEnabled(true);
                if (res.status == Resource.Status.SUCCESS) {
                    dialog.dismiss();
                    Toast.makeText(requireContext(), "Product updated!", Toast.LENGTH_SHORT).show();
                    loadProducts();
                } else if (res.message != null && res.message.startsWith("OFFLINE_QUEUED:")) {
                    dialog.dismiss();
                    Toast.makeText(requireContext(), res.message.replace("OFFLINE_QUEUED:", "").trim(), Toast.LENGTH_LONG).show();
                } else {
                    Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show();
                }
            });
        }
    }

    private void showQuickAddStockDialog(ProductDto p) {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad / 2, pad, pad / 2);

        TextView tvInfo = new TextView(requireContext());
        tvInfo.setText("Current stock: " + p.quantity + " " + (p.unit != null ? p.unit : "pcs"));
        tvInfo.setTextSize(15f);
        box.addView(tvInfo);

        android.widget.EditText etAdd = new android.widget.EditText(requireContext());
        etAdd.setHint("Quantity to add (e.g. 10)");
        etAdd.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        box.addView(etAdd);

        new AlertDialog.Builder(requireContext())
                .setTitle("Increase Stock: " + p.name)
                .setView(box)
                .setPositiveButton("Add Stock", (d, w) -> {
                    int add = parseInt(etAdd.getText() != null ? etAdd.getText().toString().trim() : "", 0);
                    if (add <= 0) {
                        Toast.makeText(requireContext(), "Enter a positive quantity to add", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Map<String, Object> body = new HashMap<>();
                    body.put("add_stock", add);
                    viewModel.updateProduct(p.id, body).observe(getViewLifecycleOwner(), res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS && res.data != null) {
                            Toast.makeText(requireContext(),
                                    "Stock updated to " + res.data.quantity + "!",
                                    Toast.LENGTH_SHORT).show();
                            loadProducts();
                        } else if (res.message != null && res.message.startsWith("OFFLINE_QUEUED:")) {
                            Toast.makeText(requireContext(), res.message.replace("OFFLINE_QUEUED:", "").trim(), Toast.LENGTH_LONG).show();
                        } else {
                            Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(ProductDto p) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Delete Product?")
                .setMessage("Are you sure you want to delete '" + p.name + "'? Historical bills will be preserved.")
                .setPositiveButton("Delete", (d, w) -> viewModel.deleteProduct(p.id).observe(getViewLifecycleOwner(), res -> {
                    if (res != null && res.status == Resource.Status.SUCCESS) {
                        Toast.makeText(requireContext(), "Product deleted", Toast.LENGTH_SHORT).show();
                        loadProducts();
                    } else if (res != null && res.status == Resource.Status.ERROR) {
                        Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show();
                    }
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private String textOf(android.widget.EditText et) {
        return et.getText() != null ? et.getText().toString().trim() : "";
    }

    private double parseDouble(String s, double def) {
        try { return Double.parseDouble(s); } catch (Exception e) { return def; }
    }

    private int parseInt(String s, int def) {
        try { return Integer.parseInt(s); } catch (Exception e) { return def; }
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
