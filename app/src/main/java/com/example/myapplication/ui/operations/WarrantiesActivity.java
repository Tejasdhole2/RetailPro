package com.example.myapplication.ui.operations;

import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.R;
import com.example.myapplication.data.model.WarrantyDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityOperationsListBinding;
import com.example.myapplication.databinding.ItemPersonCardBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.Resource;
import com.google.android.material.chip.Chip;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class WarrantiesActivity extends BaseActivity {
    private ActivityOperationsListBinding binding;
    private RetailRepository repo;
    private final List<WarrantyDto> items = new ArrayList<>();
    private WarrantyAdapter adapter;
    private String selectedStatus = "";

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOperationsListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setTitle("Warranty & Serial Tracker");
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.fabAdd.setVisibility(View.GONE);
        binding.scrollFilterChips.setVisibility(View.VISIBLE);

        repo = new RetailRepository(this);
        adapter = new WarrantyAdapter();
        binding.rvItems.setLayoutManager(new LinearLayoutManager(this));
        binding.rvItems.setAdapter(adapter);

        String[] labels = {"All", "Expiring Soon (30d)", "Active", "Claimed", "Replaced", "Expired"};
        String[] values = {"", "EXPIRING", "ACTIVE", "CLAIMED", "REPLACED", "EXPIRED"};
        for (int i = 0; i < labels.length; i++) {
            final String val = values[i];
            Chip chip = new Chip(this);
            chip.setText(labels[i]);
            chip.setCheckable(true);
            chip.setChecked(i == 0);
            chip.setOnClickListener(v -> {
                selectedStatus = val;
                loadWarranties();
            });
            binding.chipGroupFilters.addView(chip);
        }

        binding.swipeRefresh.setOnRefreshListener(this::loadWarranties);
        binding.btnSearch.setOnClickListener(v -> loadWarranties());
        loadWarranties();
    }

    private void loadWarranties() {
        String q = binding.etSearch.getText() != null ? binding.etSearch.getText().toString().trim() : "";
        repo.getWarranties(q, selectedStatus).observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeRefresh.setRefreshing(true);
            } else {
                binding.swipeRefresh.setRefreshing(false);
                if (res.status == Resource.Status.SUCCESS && res.data != null) {
                    items.clear();
                    items.addAll(res.data);
                    adapter.notifyDataSetChanged();
                    binding.tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                } else if (res.message != null) {
                    Toast.makeText(this, res.message, Toast.LENGTH_SHORT).show();
                }
            }
        });
    }

    private void showStatusActionDialog(WarrantyDto w) {
        final String[] statuses = {"ACTIVE", "CLAIMED", "REPLACED"};
        new AlertDialog.Builder(this)
                .setTitle("Update Warranty Status: " + w.productName)
                .setItems(statuses, (d, which) -> {
                    Map<String, Object> body = new HashMap<>();
                    body.put("status", statuses[which]);
                    repo.updateWarranty(w.id, body).observe(this, res -> {
                        if (res != null && res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Warranty marked " + statuses[which], Toast.LENGTH_SHORT).show();
                            loadWarranties();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    class WarrantyAdapter extends RecyclerView.Adapter<WarrantyAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemPersonCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            WarrantyDto w = items.get(position);
            h.b.tvPersonName.setText(w.productName + " (" + w.warrantyMonths + "m)");
            String exp = (w.expiryDate != null && w.expiryDate.length() >= 10) ? w.expiryDate.substring(0, 10) : "-";
            String statusBadge = w.expiringSoon ? w.status + " • EXPIRING SOON" : w.status;
            h.b.tvPersonMeta.setText(
                    "Status: " + statusBadge
                            + "\nCustomer: " + (w.customerName != null ? w.customerName : "Walk-in")
                            + (w.serialNumber != null ? "  •  SN: " + w.serialNumber : "")
                            + (w.invoiceNumber != null ? "  •  Bill: " + w.invoiceNumber : "")
                            + "\nExpires: " + exp + " (" + w.daysRemaining + "d left)"
            );
            h.b.btnDeletePerson.setVisibility(View.GONE);
            h.b.btnEditPerson.setOnClickListener(v -> showStatusActionDialog(w));
        }

        @Override
        public int getItemCount() {
            return items.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemPersonCardBinding b;
            VH(ItemPersonCardBinding b) { super(b.getRoot()); this.b = b; }
        }
    }
}
