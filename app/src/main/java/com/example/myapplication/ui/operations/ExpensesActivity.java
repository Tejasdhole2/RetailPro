package com.example.myapplication.ui.operations;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.R;
import com.example.myapplication.data.model.ExpenseDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityOperationsListBinding;
import com.example.myapplication.databinding.ItemPersonCardBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.CurrencyUtils;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import com.google.gson.Gson;
import com.google.gson.reflect.TypeToken;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ExpensesActivity extends BaseActivity {
    private ActivityOperationsListBinding binding;
    private RetailRepository repo;
    private boolean isAdmin;
    private final List<ExpenseDto> items = new ArrayList<>();
    private ExpenseAdapter adapter;
    private final Gson gson = new Gson();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOperationsListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setTitle("Shop Expenses");
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.layoutSearchRow.setVisibility(View.GONE);
        binding.tvSummaryBanner.setVisibility(View.VISIBLE);
        binding.fabAdd.setText("Add Expense");

        repo = new RetailRepository(this);
        isAdmin = new SessionManager(this).isAdmin();
        adapter = new ExpenseAdapter();
        binding.rvItems.setLayoutManager(new LinearLayoutManager(this));
        binding.rvItems.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadExpenses);
        binding.fabAdd.setOnClickListener(v -> showAddExpenseDialog());
        loadExpenses();
    }

    private void loadExpenses() {
        repo.getExpenses("", "").observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeRefresh.setRefreshing(true);
            } else {
                binding.swipeRefresh.setRefreshing(false);
                if (res.status == Resource.Status.SUCCESS && res.data != null) {
                    Object totalObj = res.data.get("total");
                    double total = totalObj instanceof Number ? ((Number) totalObj).doubleValue() : 0.0;
                    binding.tvSummaryBanner.setText("Total Recorded Expenses: " + CurrencyUtils.format(total));
                    items.clear();
                    List<ExpenseDto> parsed = gson.fromJson(
                            gson.toJson(res.data.get("items")),
                            new TypeToken<List<ExpenseDto>>() {}.getType());
                    if (parsed != null) items.addAll(parsed);
                    adapter.notifyDataSetChanged();
                    binding.tvEmpty.setVisibility(items.isEmpty() ? View.VISIBLE : View.GONE);
                }
            }
        });
    }

    private void showAddExpenseDialog() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etTitle = new EditText(this);
        etTitle.setHint("Expense Title * (e.g. Shop Rent / Transport)");
        box.addView(etTitle);

        EditText etCategory = new EditText(this);
        etCategory.setHint("Category (Electricity / Rent / Staff / Transport)");
        etCategory.setText("General");
        box.addView(etCategory);

        EditText etAmount = new EditText(this);
        etAmount.setHint("Amount (₹) *");
        etAmount.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        box.addView(etAmount);

        new AlertDialog.Builder(this)
                .setTitle("Record Shop Expense")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String title = etTitle.getText().toString().trim();
                    double amt = 0;
                    try { amt = Double.parseDouble(etAmount.getText().toString().trim()); } catch (Exception ignored) {}
                    if (title.isEmpty() || amt <= 0) {
                        Toast.makeText(this, "Enter valid title and amount", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Map<String, Object> body = new HashMap<>();
                    body.put("title", title);
                    body.put("category", etCategory.getText().toString().trim());
                    body.put("amount", amt);
                    repo.createExpense(body).observe(this, res -> {
                        if (res != null && res.status == Resource.Status.SUCCESS) {
                            Toast.makeText(this, "Expense saved", Toast.LENGTH_SHORT).show();
                            loadExpenses();
                        } else if (res != null && res.status == Resource.Status.ERROR) {
                            Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    class ExpenseAdapter extends RecyclerView.Adapter<ExpenseAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemPersonCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            ExpenseDto e = items.get(position);
            h.b.tvPersonName.setText(e.title + "  —  " + CurrencyUtils.format(e.amount));
            String date = (e.expenseDate != null && e.expenseDate.length() >= 10) ? e.expenseDate.substring(0, 10) : "";
            h.b.tvPersonMeta.setText(e.category + "  •  " + date + (e.userName != null ? "  •  " + e.userName : ""));
            h.b.btnEditPerson.setVisibility(View.GONE);
            h.b.btnDeletePerson.setVisibility(isAdmin ? View.VISIBLE : View.GONE);
            h.b.btnDeletePerson.setOnClickListener(v ->
                    new AlertDialog.Builder(ExpensesActivity.this)
                            .setTitle("Delete Expense?")
                            .setMessage("Remove '" + e.title + "'?")
                            .setPositiveButton("Delete", (d, w) -> repo.deleteExpense(e.id).observe(ExpensesActivity.this, r -> {
                                if (r != null && r.status == Resource.Status.SUCCESS) loadExpenses();
                            }))
                            .setNegativeButton("Cancel", null)
                            .show());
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
