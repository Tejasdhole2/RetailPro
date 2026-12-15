package com.example.myapplication.ui.billing;

import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.ViewGroup;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityBillsHistoryBinding;
import com.example.myapplication.databinding.ItemBillHistoryBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.Resource;
import java.util.ArrayList;
import java.util.List;

public class BillsHistoryActivity extends BaseActivity {
    private ActivityBillsHistoryBinding binding;
    private RetailRepository repo;
    private final List<BillDto> bills = new ArrayList<>();
    private BillsAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityBillsHistoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        repo = new RetailRepository(this);
        boolean isAdmin = new com.example.myapplication.util.SessionManager(this).isAdmin();
        adapter = new BillsAdapter(bills, isAdmin, new BillsAdapter.BillActionListener() {
            @Override
            public void onOpen(BillDto bill) {
                if (bill.id <= 0) {
                    new androidx.appcompat.app.AlertDialog.Builder(BillsHistoryActivity.this)
                            .setTitle("Pending Cloud Sync")
                            .setMessage("This bill is saved safely on your device and marked as Pending Sync. An official invoice number will be assigned automatically once uploaded to the cloud.")
                            .setPositiveButton("Sync Now", (d, w) -> repo.syncPendingBills().observe(BillsHistoryActivity.this, res -> {
                                if (res == null || res.status == com.example.myapplication.util.Resource.Status.LOADING) return;
                                Toast.makeText(BillsHistoryActivity.this,
                                        res.data != null ? res.data : com.example.myapplication.data.remote.ApiErrorClassifier.stripPrefix(res.message),
                                        Toast.LENGTH_SHORT).show();
                                loadBills();
                            }))
                            .setNegativeButton("Close", null)
                            .show();
                    return;
                }
                Intent intent = new Intent(BillsHistoryActivity.this, InvoiceActivity.class);
                intent.putExtra(InvoiceActivity.EXTRA_BILL_ID, bill.id);
                startActivity(intent);
            }

            @Override
            public void onDelete(BillDto bill) {
                confirmDeleteBill(bill);
            }
        });
        binding.rvBills.setLayoutManager(new LinearLayoutManager(this));
        binding.rvBills.setAdapter(adapter);

        binding.swipeBills.setOnRefreshListener(this::loadBills);
        binding.btnSearchBills.setOnClickListener(v -> loadBills());

        loadBills();
    }

    private void loadBills() {
        String q = binding.etSearchBills.getText() != null ? binding.etSearchBills.getText().toString().trim() : "";
        repo.getBills(1, q).observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeBills.setRefreshing(true);
            } else {
                binding.swipeBills.setRefreshing(false);
                if (res.data != null) {
                    bills.clear();
                    bills.addAll(res.data);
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

    private void confirmDeleteBill(BillDto bill) {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("Delete Bill " + bill.invoiceNumber + "?")
                .setMessage("This will cancel the bill and restore all sold product quantities back to inventory.")
                .setPositiveButton("Delete & Restore Stock", (d, w) ->
                        repo.deleteBill(bill.id).observe(this, res -> {
                            if (res == null || res.status == Resource.Status.LOADING) return;
                            if (res.status == Resource.Status.SUCCESS) {
                                Toast.makeText(this, "Bill deleted and stock restored", Toast.LENGTH_SHORT).show();
                                loadBills();
                            } else {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                            }
                        }))
                .setNegativeButton("Cancel", null)
                .show();
    }

    private static class BillsAdapter extends RecyclerView.Adapter<BillsAdapter.VH> {
        interface BillActionListener {
            void onOpen(BillDto bill);
            void onDelete(BillDto bill);
        }

        private final List<BillDto> list;
        private final boolean isAdmin;
        private final BillActionListener listener;

        BillsAdapter(List<BillDto> list, boolean isAdmin, BillActionListener listener) {
            this.list = list;
            this.isAdmin = isAdmin;
            this.listener = listener;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemBillHistoryBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            BillDto b = list.get(position);
            holder.binding.tvInvoiceNo.setText(b.invoiceNumber);
            holder.binding.tvCustomerDate.setText(
                    (b.customerName != null ? b.customerName : "Walk-in")
                            + "  •  " + (b.billedAt != null ? b.billedAt.replace("T", " ") : "")
            );
            holder.binding.tvBillTotal.setText(CurrencyUtils.format(b.totalAmount));
            holder.binding.tvPayMethod.setText(b.paymentMethod != null ? b.paymentMethod : "CASH");
            holder.itemView.setOnClickListener(v -> listener.onOpen(b));
            holder.binding.btnDeleteBill.setVisibility((isAdmin && b.id > 0) ? android.view.View.VISIBLE : android.view.View.GONE);
            holder.binding.btnDeleteBill.setOnClickListener(v -> listener.onDelete(b));
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        static class VH extends RecyclerView.ViewHolder {
            final ItemBillHistoryBinding binding;
            VH(ItemBillHistoryBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
