package com.example.myapplication.ui.inventory;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.R;
import com.example.myapplication.data.model.InventorySummaryDto;
import com.example.myapplication.data.model.InventoryTransactionDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.model.SupplierDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityInventoryBinding;
import com.example.myapplication.databinding.ItemInventoryBinding;
import com.example.myapplication.databinding.ItemInventoryTxBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class InventoryActivity extends BaseActivity {
    private ActivityInventoryBinding binding;
    private RetailRepository repo;
    private boolean isAdmin;
    private boolean showingHistory = false;
    private String statusFilter = "";
    private final List<ProductDto> products = new ArrayList<>();
    private final List<InventoryTransactionDto> transactions = new ArrayList<>();
    private final List<SupplierDto> suppliers = new ArrayList<>();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityInventoryBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());

        repo = new RetailRepository(this);
        isAdmin = new SessionManager(this).isAdmin();

        binding.rvInventory.setLayoutManager(new LinearLayoutManager(this));
        binding.swipeInv.setOnRefreshListener(this::loadData);
        binding.btnSearchInv.setOnClickListener(v -> loadData());

        binding.chipGroupInv.setOnCheckedStateChangeListener((g, ids) -> {
            showingHistory = ids.contains(R.id.chipInvHistory);
            if (ids.contains(R.id.chipInvLow)) statusFilter = "LOW_STOCK";
            else if (ids.contains(R.id.chipInvOut)) statusFilter = "OUT_OF_STOCK";
            else statusFilter = "";
            loadData();
        });

        repo.getSuppliers("").observe(this, res -> {
            if (res != null && res.status == Resource.Status.SUCCESS && res.data != null) {
                suppliers.clear();
                suppliers.addAll(res.data);
            }
        });

        loadData();
    }

    private void loadData() {
        if (showingHistory) {
            repo.getInventoryTransactions().observe(this, res -> {
                if (res == null) return;
                if (res.status == Resource.Status.LOADING) {
                    binding.swipeInv.setRefreshing(true);
                } else {
                    binding.swipeInv.setRefreshing(false);
                    if (res.status == Resource.Status.SUCCESS && res.data != null) {
                        transactions.clear();
                        transactions.addAll(res.data);
                        binding.rvInventory.setAdapter(new TxAdapter(transactions));
                    } else if (res.message != null) {
                        Toast.makeText(this, res.message, Toast.LENGTH_SHORT).show();
                    }
                }
            });
        } else {
            String q = binding.etSearchInv.getText() != null ? binding.etSearchInv.getText().toString().trim() : "";
            repo.getInventory(q, statusFilter).observe(this, res -> {
                if (res == null) return;
                if (res.status == Resource.Status.LOADING) {
                    binding.swipeInv.setRefreshing(true);
                } else {
                    binding.swipeInv.setRefreshing(false);
                    if (res.status == Resource.Status.SUCCESS && res.data != null) {
                        InventorySummaryDto.Summary s = res.data.summary;
                        if (s != null) {
                            binding.tvInventorySummary.setText(
                                    "Total Units: " + s.totalUnits
                                            + "  |  Low Stock: " + s.lowStockCount
                                            + "  |  Out: " + s.outOfStockCount
                                            + "\nStock Cost Value: " + CurrencyUtils.format(s.inventoryCostValue)
                            );
                        }
                        products.clear();
                        if (res.data.items != null) products.addAll(res.data.items);
                        binding.rvInventory.setAdapter(new InvAdapter());
                    } else if (res.message != null) {
                        Toast.makeText(this, res.message, Toast.LENGTH_SHORT).show();
                    }
                }
            });
        }
    }

    private void showStockInDialog(ProductDto p) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        Spinner spSup = new Spinner(this);
        List<String> supNames = new ArrayList<>();
        supNames.add("No Supplier");
        for (SupplierDto s : suppliers) supNames.add(s.name);
        spSup.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, supNames));
        box.addView(spSup);

        EditText etQty = new EditText(this);
        etQty.setHint("Quantity to add *");
        etQty.setInputType(InputType.TYPE_CLASS_NUMBER);
        box.addView(etQty);

        EditText etCost = new EditText(this);
        etCost.setHint("Purchase unit cost (₹)");
        etCost.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        etCost.setText(String.valueOf(p.purchasePrice));
        box.addView(etCost);

        EditText etNotes = new EditText(this);
        etNotes.setHint("Purchase notes (e.g. Invoice #)");
        box.addView(etNotes);

        new AlertDialog.Builder(this)
                .setTitle("Stock In: " + p.name)
                .setView(box)
                .setPositiveButton("Add Stock", (d, w) -> {
                    String qStr = etQty.getText().toString().trim();
                    if (qStr.isEmpty()) return;
                    Map<String, Object> body = new HashMap<>();
                    body.put("product_id", p.id);
                    body.put("quantity", Integer.parseInt(qStr));
                    String costStr = etCost.getText().toString().trim();
                    if (!costStr.isEmpty()) body.put("unit_cost", Double.parseDouble(costStr));
                    int sIdx = spSup.getSelectedItemPosition();
                    if (sIdx > 0) body.put("supplier_id", suppliers.get(sIdx - 1).id);
                    body.put("notes", etNotes.getText().toString().trim());

                    repo.stockIn(body).observe(this, res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Stock updated!", Toast.LENGTH_SHORT).show();
                            loadData();
                        } else {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showAdjustDialog(ProductDto p) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etDelta = new EditText(this);
        etDelta.setHint("Quantity change (e.g. -3 or +5)");
        etDelta.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_SIGNED);
        box.addView(etDelta);

        EditText etReason = new EditText(this);
        etReason.setHint("Reason (e.g. Damaged, Audit count) *");
        box.addView(etReason);

        new AlertDialog.Builder(this)
                .setTitle("Adjust Stock: " + p.name + " (Current: " + p.quantity + ")")
                .setView(box)
                .setPositiveButton("Apply", (d, w) -> {
                    String deltaStr = etDelta.getText().toString().trim();
                    String reason = etReason.getText().toString().trim();
                    if (deltaStr.isEmpty() || reason.isEmpty()) {
                        Toast.makeText(this, "Enter both change and reason", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Map<String, Object> body = new HashMap<>();
                    body.put("product_id", p.id);
                    body.put("quantity_change", Integer.parseInt(deltaStr));
                    body.put("reason", reason);

                    repo.adjustStock(body).observe(this, res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Stock adjusted", Toast.LENGTH_SHORT).show();
                            loadData();
                        } else {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private class InvAdapter extends RecyclerView.Adapter<InvAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemInventoryBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            ProductDto p = products.get(position);
            holder.binding.tvInvName.setText(p.name);
            holder.binding.tvInvMeta.setText("Barcode: " + p.barcode + "  •  Alert at ≤ " + p.lowStockThreshold);

            if (p.quantity <= 0) {
                holder.binding.tvInvQtyBadge.setText("OUT (0)");
                holder.binding.tvInvQtyBadge.setBackgroundResource(R.drawable.bg_badge_error);
                holder.binding.tvInvQtyBadge.setTextColor(getColor(R.color.rp_error));
            } else if (p.quantity <= p.lowStockThreshold) {
                holder.binding.tvInvQtyBadge.setText("LOW: " + p.quantity);
                holder.binding.tvInvQtyBadge.setBackgroundResource(R.drawable.bg_badge_warning);
                holder.binding.tvInvQtyBadge.setTextColor(getColor(R.color.rp_warning));
            } else {
                holder.binding.tvInvQtyBadge.setText("QTY: " + p.quantity);
                holder.binding.tvInvQtyBadge.setBackgroundResource(R.drawable.bg_badge_success);
                holder.binding.tvInvQtyBadge.setTextColor(getColor(R.color.rp_success));
            }

            holder.binding.layoutInvActions.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            holder.binding.btnStockIn.setOnClickListener(v -> showStockInDialog(p));
            holder.binding.btnAdjustStock.setOnClickListener(v -> showAdjustDialog(p));
        }

        @Override
        public int getItemCount() {
            return products.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemInventoryBinding binding;
            VH(ItemInventoryBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }

    private class TxAdapter extends RecyclerView.Adapter<TxAdapter.VH> {
        private final List<InventoryTransactionDto> list;

        TxAdapter(List<InventoryTransactionDto> list) {
            this.list = list;
        }

        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemInventoryTxBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH holder, int position) {
            InventoryTransactionDto tx = list.get(position);
            holder.binding.tvTxTitle.setText(tx.productName + " (" + tx.transactionType + ")");
            String sign = tx.quantityChange > 0 ? "+" : "";
            holder.binding.tvTxDelta.setText(sign + tx.quantityChange);
            holder.binding.tvTxDelta.setTextColor(getColor(tx.quantityChange >= 0 ? R.color.rp_success : R.color.rp_error));
            holder.binding.tvTxMeta.setText(
                    "Stock: " + tx.previousStock + " → " + tx.newStock
                            + "  •  " + tx.reason
                            + "\n" + (tx.createdAt != null ? tx.createdAt.replace("T", " ") : "")
            );
        }

        @Override
        public int getItemCount() {
            return list.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemInventoryTxBinding binding;
            VH(ItemInventoryTxBinding binding) {
                super(binding.getRoot());
                this.binding = binding;
            }
        }
    }
}
