package com.example.myapplication.ui.customers;

import android.content.Intent;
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
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.CustomerDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityCustomersBinding;
import com.example.myapplication.databinding.ItemPersonCardBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.ui.billing.InvoiceActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class CustomersActivity extends BaseActivity {
    private ActivityCustomersBinding binding;
    private RetailRepository repo;
    private boolean isAdmin;
    private final List<CustomerDto> customers = new ArrayList<>();
    private CustomerAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityCustomersBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        repo = new RetailRepository(this);
        isAdmin = new SessionManager(this).isAdmin();

        adapter = new CustomerAdapter();
        binding.rvCustomers.setLayoutManager(new LinearLayoutManager(this));
        binding.rvCustomers.setAdapter(adapter);

        binding.swipeCustomers.setOnRefreshListener(this::loadCustomers);
        binding.btnSearchCustomers.setOnClickListener(v -> loadCustomers());
        binding.fabAddCustomer.setOnClickListener(v -> showCustomerDialog(null));

        loadCustomers();
    }

    private void loadCustomers() {
        String q = binding.etSearchCustomers.getText() != null
                ? binding.etSearchCustomers.getText().toString().trim() : "";
        repo.getCustomers(q).observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeCustomers.setRefreshing(true);
            } else {
                binding.swipeCustomers.setRefreshing(false);
                if (res.data != null) {
                    customers.clear();
                    customers.addAll(res.data);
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

    private void showCustomerHistory(CustomerDto c) {
        repo.getCustomerDetail(c.id).observe(this, res -> {
            if (res == null || res.status == Resource.Status.LOADING) return;
            if (res.status == Resource.Status.SUCCESS && res.data != null) {
                CustomerDto detail = res.data;
                List<BillDto> inv = detail.invoices != null ? detail.invoices : new ArrayList<>();
                String[] lines = new String[Math.max(1, inv.size())];
                if (inv.isEmpty()) {
                    lines[0] = "No invoices yet for this customer.";
                } else {
                    for (int i = 0; i < inv.size(); i++) {
                        BillDto b = inv.get(i);
                        lines[i] = b.invoiceNumber + "  •  " + CurrencyUtils.format(b.totalAmount)
                                + " (" + b.paymentMethod + ")";
                    }
                }
                AlertDialog.Builder dlg = new AlertDialog.Builder(this)
                        .setTitle(detail.name + " • Pts: " + detail.loyaltyPoints
                                + (detail.outstandingBalance > 0 ? " • Due: " + CurrencyUtils.format(detail.outstandingBalance) : ""))
                        .setItems(lines, (d, which) -> {
                            if (!inv.isEmpty()) {
                                Intent intent = new Intent(this, InvoiceActivity.class);
                                intent.putExtra(InvoiceActivity.EXTRA_BILL_ID, inv.get(which).id);
                                startActivity(intent);
                            }
                        })
                        .setNegativeButton("Close", null);
                if (detail.outstandingBalance > 0) {
                    dlg.setPositiveButton("Settle Due", (d, w) -> showSettleDueDialog(detail));
                }
                dlg.show();
            }
        });
    }

    private void showSettleDueDialog(CustomerDto c) {
        EditText etAmt = new EditText(this);
        etAmt.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etAmt.setText(String.valueOf(c.outstandingBalance));
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        etAmt.setPadding(pad, pad, pad, pad);
        new AlertDialog.Builder(this)
                .setTitle("Collect Due from " + c.name)
                .setMessage("Outstanding balance: " + CurrencyUtils.format(c.outstandingBalance))
                .setView(etAmt)
                .setPositiveButton("Record Payment", (d, w) -> {
                    double amt = 0;
                    try { amt = Double.parseDouble(etAmt.getText().toString().trim()); } catch (Exception ignored) {}
                    if (amt <= 0) return;
                    repo.settleCustomer(c.id, amt).observe(this, res -> {
                        if (res != null && res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Due balance updated!", Toast.LENGTH_SHORT).show();
                            loadCustomers();
                        } else if (res != null && res.status == Resource.Status.ERROR) {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showCustomerDialog(@Nullable CustomerDto existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etName = new EditText(this);
        etName.setHint("Customer Name *");
        box.addView(etName);

        EditText etPhone = new EditText(this);
        etPhone.setHint("Phone Number *");
        etPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        box.addView(etPhone);

        EditText etEmail = new EditText(this);
        etEmail.setHint("Email (optional)");
        etEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        box.addView(etEmail);

        EditText etAddr = new EditText(this);
        etAddr.setHint("Address (optional)");
        box.addView(etAddr);

        if (existing != null) {
            etName.setText(existing.name);
            etPhone.setText(existing.phone);
            etEmail.setText(existing.email);
            etAddr.setText(existing.address);
        }

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add Customer" : "Edit Customer")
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
                    body.put("phone", phone);
                    body.put("email", etEmail.getText().toString().trim());
                    body.put("address", etAddr.getText().toString().trim());

                    if (existing == null) {
                        repo.createCustomer(body).observe(this, res -> {
                            if (res != null && res.status == Resource.Status.SUCCESS) {
                                Toast.makeText(this, "Customer added", Toast.LENGTH_SHORT).show();
                                loadCustomers();
                            } else if (res != null && res.status == Resource.Status.ERROR) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                            }
                        });
                    } else {
                        repo.updateCustomer(existing.id, body).observe(this, res -> {
                            if (res != null && res.status == Resource.Status.SUCCESS) {
                                Toast.makeText(this, "Customer updated", Toast.LENGTH_SHORT).show();
                                loadCustomers();
                            } else if (res != null && res.status == Resource.Status.ERROR) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void confirmDelete(CustomerDto c) {
        new AlertDialog.Builder(this)
                .setTitle("Delete Customer?")
                .setMessage("Remove '" + c.name + "' from active customers?")
                .setPositiveButton("Delete", (d, w) -> repo.deleteCustomer(c.id).observe(this, res -> {
                    if (res != null && res.status == Resource.Status.SUCCESS) {
                        loadCustomers();
                    } else if (res != null && res.status == Resource.Status.ERROR) {
                        Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                    }
                }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private class CustomerAdapter extends RecyclerView.Adapter<CustomerAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemPersonCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            CustomerDto c = customers.get(position);
            holder.binding.tvPersonName.setText(c.name);
            holder.binding.tvPersonMeta.setText(
                    "Phone: " + c.phone
                            + "  •  Visits: " + c.visitCount
                            + "  •  Points: " + c.loyaltyPoints
                            + "\nPurchases: " + CurrencyUtils.format(c.totalPurchases)
                            + (c.outstandingBalance > 0 ? "  •  Due: " + CurrencyUtils.format(c.outstandingBalance) : "")
            );
            holder.itemView.setOnClickListener(v -> showCustomerHistory(c));
            holder.binding.btnEditPerson.setOnClickListener(v -> showCustomerDialog(c));
            holder.binding.btnDeletePerson.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            holder.binding.btnDeletePerson.setOnClickListener(v -> confirmDelete(c));
        }

        @Override
        public int getItemCount() {
            return customers.size();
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
