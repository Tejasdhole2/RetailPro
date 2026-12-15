package com.example.myapplication.ui.operations;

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
import com.example.myapplication.data.model.BillDto;
import com.example.myapplication.data.model.ProductDto;
import com.example.myapplication.data.model.SalesReturnDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityOperationsListBinding;
import com.example.myapplication.databinding.ItemPersonCardBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.Resource;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ReturnsActivity extends BaseActivity {
    private ActivityOperationsListBinding binding;
    private RetailRepository repo;
    private final List<SalesReturnDto> returnsList = new ArrayList<>();
    private final List<BillDto> recentBills = new ArrayList<>();
    private final List<ProductDto> products = new ArrayList<>();
    private ReturnAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOperationsListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setTitle("Returns & Replacements");
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.layoutSearchRow.setVisibility(View.GONE);
        binding.fabAdd.setText("New Return");

        repo = new RetailRepository(this);
        adapter = new ReturnAdapter();
        binding.rvItems.setLayoutManager(new LinearLayoutManager(this));
        binding.rvItems.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadReturns);
        binding.fabAdd.setOnClickListener(v -> showNewReturnDialog());

        repo.getBills(1, "").observe(this, r -> {
            if (r != null && r.data != null) {
                recentBills.clear();
                recentBills.addAll(r.data);
            }
        });
        repo.getProducts(1, 100, "", null, null).observe(this, r -> {
            if (r != null && r.data != null) {
                products.clear();
                products.addAll(r.data);
            }
        });
        loadReturns();
    }

    private void loadReturns() {
        repo.getReturns().observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeRefresh.setRefreshing(true);
            } else {
                binding.swipeRefresh.setRefreshing(false);
                if (res.status == Resource.Status.SUCCESS && res.data != null) {
                    returnsList.clear();
                    returnsList.addAll(res.data);
                    adapter.notifyDataSetChanged();
                    binding.tvEmpty.setVisibility(returnsList.isEmpty() ? View.VISIBLE : View.GONE);
                }
            }
        });
    }

    private void showNewReturnDialog() {
        if (recentBills.isEmpty() || products.isEmpty()) {
            Toast.makeText(this, "Need at least one saved bill and product to log a return.", Toast.LENGTH_LONG).show();
            return;
        }
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        Spinner spBill = new Spinner(this);
        List<String> billLabels = new ArrayList<>();
        for (BillDto b : recentBills) {
            billLabels.add(b.invoiceNumber + " (" + CurrencyUtils.format(b.totalAmount) + ")");
        }
        spBill.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, billLabels));
        box.addView(spBill);

        Spinner spProd = new Spinner(this);
        List<String> prodLabels = new ArrayList<>();
        for (ProductDto p : products) {
            prodLabels.add(p.name);
        }
        spProd.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, prodLabels));
        box.addView(spProd);

        Spinner spType = new Spinner(this);
        spType.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item,
                new String[]{"REFUND", "REPLACEMENT", "EXCHANGE"}));
        box.addView(spType);

        EditText etQty = new EditText(this);
        etQty.setHint("Quantity");
        etQty.setInputType(InputType.TYPE_CLASS_NUMBER);
        etQty.setText("1");
        box.addView(etQty);

        EditText etReason = new EditText(this);
        etReason.setHint("Reason (e.g. Defective item / Warranty exchange)");
        box.addView(etReason);

        new AlertDialog.Builder(this)
                .setTitle("Log Return / Replacement")
                .setView(box)
                .setPositiveButton("Submit", (d, w) -> {
                    int qty = 1;
                    try { qty = Integer.parseInt(etQty.getText().toString().trim()); } catch (Exception ignored) {}
                    Map<String, Object> body = new HashMap<>();
                    body.put("bill_id", recentBills.get(spBill.getSelectedItemPosition()).id);
                    body.put("product_id", products.get(spProd.getSelectedItemPosition()).id);
                    body.put("return_type", spType.getSelectedItem().toString());
                    body.put("quantity", qty);
                    body.put("reason", etReason.getText().toString().trim().isEmpty()
                            ? "Customer return" : etReason.getText().toString().trim());
                    repo.createReturn(body).observe(this, res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Return / Replacement recorded!", Toast.LENGTH_SHORT).show();
                            loadReturns();
                        } else {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    class ReturnAdapter extends RecyclerView.Adapter<ReturnAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemPersonCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            SalesReturnDto r = returnsList.get(position);
            h.b.tvPersonName.setText(r.returnNumber + "  •  " + r.returnType);
            h.b.tvPersonMeta.setText(
                    r.productName + " x" + r.quantity
                            + "  •  Bill: " + r.invoiceNumber
                            + "\nReason: " + r.reason
                            + "\n" + (r.refundAmount > 0 ? "Refund: " + CurrencyUtils.format(r.refundAmount) : "Unit Replaced")
            );
            h.b.btnEditPerson.setVisibility(View.GONE);
            h.b.btnDeletePerson.setVisibility(View.GONE);
        }

        @Override
        public int getItemCount() {
            return returnsList.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemPersonCardBinding b;
            VH(ItemPersonCardBinding b) { super(b.getRoot()); this.b = b; }
        }
    }
}
