package com.example.myapplication.ui.suppliers;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.data.model.SupplierDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivitySuppliersBinding;
import com.example.myapplication.databinding.ItemPersonCardBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class SuppliersActivity extends BaseActivity {
    private ActivitySuppliersBinding binding;
    private RetailRepository repo;
    private boolean isAdmin;
    private final List<SupplierDto> suppliers = new ArrayList<>();
    private SupplierAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivitySuppliersBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        repo = new RetailRepository(this);
        isAdmin = new SessionManager(this).isAdmin();

        adapter = new SupplierAdapter();
        binding.rvSuppliers.setLayoutManager(new LinearLayoutManager(this));
        binding.rvSuppliers.setAdapter(adapter);
        binding.swipeSuppliers.setOnRefreshListener(this::loadSuppliers);

        binding.fabAddSupplier.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
        binding.fabAddSupplier.setOnClickListener(v -> showSupplierDialog(null));

        loadSuppliers();
    }

    private void loadSuppliers() {
        repo.getSuppliers("").observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeSuppliers.setRefreshing(true);
            } else {
                binding.swipeSuppliers.setRefreshing(false);
                if (res.data != null) {
                    suppliers.clear();
                    suppliers.addAll(res.data);
                    adapter.notifyDataSetChanged();
                }
                if (res.status == Resource.Status.ERROR && res.message != null) {
                    Toast.makeText(this,
                            com.example.myapplication.data.remote.ApiErrorClassifier.stripPrefix(res.message),
                            Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void showSupplierReport(SupplierDto s) {
        repo.getSupplierDetail(s.id).observe(this, res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            if (res.status == Resource.Status.SUCCESS && res.data != null) {
                SupplierDto d = res.data;
                StringBuilder sb = new StringBuilder();
                sb.append("Contact: ").append(d.contactPerson != null ? d.contactPerson : "-").append("\n");
                sb.append("Phone: ").append(d.phone).append("\n");
                if (d.gstin != null) sb.append("GSTIN: ").append(d.gstin).append("\n");
                sb.append("Total Supplied: ").append(CurrencyUtils.format(d.totalSuppliedAmount)).append("\n");
                sb.append("Outstanding Balance: ").append(CurrencyUtils.format(d.outstandingBalance)).append("\n");
                sb.append("Purchase Orders: ").append(d.purchaseCount).append("\n\n");
                if (d.purchases != null && !d.purchases.isEmpty()) {
                    sb.append("Recent Purchases:\n");
                    for (SupplierDto.PurchaseSummary p : d.purchases) {
                        sb.append("• ").append(p.purchaseNumber)
                                .append(" — ").append(CurrencyUtils.format(p.totalAmount)).append("\n");
                    }
                } else {
                    sb.append("No stock purchase entries recorded yet.");
                }
                AlertDialog.Builder dlg = new AlertDialog.Builder(this)
                        .setTitle(d.name)
                        .setMessage(sb.toString())
                        .setPositiveButton("OK", null);
                if (isAdmin && d.outstandingBalance > 0) {
                    dlg.setNeutralButton("Pay Balance", (dl, w) -> showSettleSupplierDialog(d));
                }
                dlg.show();
            }
        });
    }

    private void showSettleSupplierDialog(SupplierDto s) {
        EditText etAmt = new EditText(this);
        etAmt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmt.setText(String.valueOf(s.outstandingBalance));
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        etAmt.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle("Pay Supplier Balance: " + s.name)
                .setView(etAmt)
                .setPositiveButton("Record Payment", (d, w) -> {
                    double amt = 0;
                    try { amt = Double.parseDouble(etAmt.getText().toString().trim()); } catch (Exception ignored) {}
                    if (amt <= 0) return;
                    repo.settleSupplier(s.id, amt).observe(this, res -> {
                        if (res != null && res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Supplier payment recorded", Toast.LENGTH_SHORT).show();
                            loadSuppliers();
                        } else if (res != null && res.status == Resource.Status.ERROR) {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showSupplierDialog(@Nullable SupplierDto existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etName = new EditText(this);
        etName.setHint("Supplier Name *");
        box.addView(etName);

        EditText etContact = new EditText(this);
        etContact.setHint("Contact Person");
        box.addView(etContact);

        EditText etPhone = new EditText(this);
        etPhone.setHint("Phone *");
        etPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        box.addView(etPhone);

        EditText etEmail = new EditText(this);
        etEmail.setHint("Email");
        box.addView(etEmail);

        EditText etGstin = new EditText(this);
        etGstin.setHint("GSTIN");
        box.addView(etGstin);

        if (existing != null) {
            etName.setText(existing.name);
            etContact.setText(existing.contactPerson);
            etPhone.setText(existing.phone);
            etEmail.setText(existing.email);
            etGstin.setText(existing.gstin);
        }

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add Supplier" : "Edit Supplier")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    String phone = etPhone.getText().toString().trim();
                    if (name.isEmpty() || phone.isEmpty()) {
                        Toast.makeText(this, "Name and phone are required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Map<String, Object> body = new HashMap<>();
                    body.put("name", name);
                    body.put("contact_person", etContact.getText().toString().trim());
                    body.put("phone", phone);
                    body.put("email", etEmail.getText().toString().trim());
                    body.put("gstin", etGstin.getText().toString().trim());

                    if (existing == null) {
                        repo.createSupplier(body).observe(this, res -> {
                            if (res != null && res.status == Resource.Status.SUCCESS) {
                                loadSuppliers();
                            } else if (res != null && res.status == Resource.Status.ERROR) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                            }
                        });
                    } else {
                        repo.updateSupplier(existing.id, body).observe(this, res -> {
                            if (res != null && res.status == Resource.Status.SUCCESS) {
                                loadSuppliers();
                            } else if (res != null && res.status == Resource.Status.ERROR) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(SupplierDto s) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Supplier?")
                .setMessage("Remove '" + s.name + "'?")
                .setPositiveButton("Delete", (d, w) -> repo.deleteSupplier(s.id).observe(this, res -> {
                    if (res != null && res.status == Resource.Status.SUCCESS) loadSuppliers();
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private class SupplierAdapter extends RecyclerView.Adapter<SupplierAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemPersonCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            SupplierDto s = suppliers.get(position);
            holder.binding.tvPersonName.setText(s.name);
            holder.binding.tvPersonMeta.setText(
                    "Phone: " + s.phone
                            + "  •  Products: " + s.productCount
                            + "\nPurchases: " + s.purchaseCount
                            + " (" + CurrencyUtils.format(s.totalSuppliedAmount) + ")"
                            + (s.outstandingBalance > 0 ? "  •  Due: " + CurrencyUtils.format(s.outstandingBalance) : "")
            );
            holder.itemView.setOnClickListener(v -> showSupplierReport(s));
            holder.binding.btnEditPerson.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            holder.binding.btnDeletePerson.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            holder.binding.btnEditPerson.setOnClickListener(v -> showSupplierDialog(s));
            holder.binding.btnDeletePerson.setOnClickListener(v -> confirmDelete(s));
        }

        @Override
        public int getItemCount() {
            return suppliers.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemPersonCardBinding binding;
            VH(ItemPersonCardBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
