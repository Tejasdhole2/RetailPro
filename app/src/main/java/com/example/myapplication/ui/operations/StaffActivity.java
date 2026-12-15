package com.example.myapplication.ui.operations;

import android.os.Bundle;
import android.text.InputType;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.Toast;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import com.example.myapplication.data.model.UserDto;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.ActivityOperationsListBinding;
import com.example.myapplication.databinding.ItemPersonCardBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.Resource;
import java.util.ArrayList;
import java.util.Locale;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class StaffActivity extends BaseActivity {
    private ActivityOperationsListBinding binding;
    private RetailRepository repo;
    private final List<UserDto> users = new ArrayList<>();
    private StaffAdapter adapter;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        binding = ActivityOperationsListBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        binding.toolbar.setTitle("Staff & User Management");
        binding.toolbar.setNavigationIcon(androidx.appcompat.R.drawable.abc_ic_ab_back_material);
        binding.toolbar.setNavigationOnClickListener(v -> finish());
        binding.layoutSearchRow.setVisibility(View.GONE);
        binding.fabAdd.setText("Add Staff");

        repo = new RetailRepository(this);
        adapter = new StaffAdapter();
        binding.rvItems.setLayoutManager(new LinearLayoutManager(this));
        binding.rvItems.setAdapter(adapter);

        binding.swipeRefresh.setOnRefreshListener(this::loadUsers);
        binding.fabAdd.setOnClickListener(v -> showUserDialog(null));
        loadUsers();
    }

    private void loadUsers() {
        repo.getUsers().observe(this, res -> {
            if (res == null) return;
            if (res.status == Resource.Status.LOADING) {
                binding.swipeRefresh.setRefreshing(true);
            } else {
                binding.swipeRefresh.setRefreshing(false);
                if (res.status == Resource.Status.SUCCESS && res.data != null) {
                    users.clear();
                    users.addAll(res.data);
                    adapter.notifyDataSetChanged();
                    binding.tvEmpty.setVisibility(users.isEmpty() ? View.VISIBLE : View.GONE);
                } else if (res.message != null) {
                    Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                }
            }
        });
    }

    private void showUserDialog(@Nullable UserDto existing) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etName = new EditText(this);
        etName.setHint("Full Name *");
        box.addView(etName);

        EditText etUser = new EditText(this);
        etUser.setHint("Username *");
        box.addView(etUser);

        EditText etPhone = new EditText(this);
        etPhone.setHint("Phone (Optional)");
        etPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        box.addView(etPhone);

        EditText etPass = new EditText(this);
        etPass.setHint(existing == null ? "Password (min 6 chars) *" : "New Password (blank = keep unchanged)");
        etPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        box.addView(etPass);

        Spinner spRole = new Spinner(this);
        spRole.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, new String[]{"staff", "admin"}));
        box.addView(spRole);

        CheckBox cbActive = new CheckBox(this);
        cbActive.setText("Account Active");
        cbActive.setChecked(existing == null || existing.isActive);
        box.addView(cbActive);

        if (existing != null) {
            etName.setText(existing.fullName);
            etUser.setText(existing.username);
            etUser.setEnabled(false);
            etPhone.setText(existing.phone);
            spRole.setSelection("admin".equalsIgnoreCase(existing.role) ? 1 : 0);
        }

        new AlertDialog.Builder(this)
                .setTitle(existing == null ? "Add Staff / Admin User" : "Edit User: " + existing.username)
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    String name = etName.getText().toString().trim();
                    String uname = etUser.getText().toString().trim();
                    String pass = etPass.getText().toString();
                    if (name.isEmpty() || (existing == null && (uname.isEmpty() || pass.length() < 6))) {
                        Toast.makeText(this, "Enter valid name, username, and 6+ char password.", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Map<String, Object> body = new HashMap<>();
                    body.put("full_name", name);
                    body.put("phone", etPhone.getText().toString().trim());
                    body.put("role", spRole.getSelectedItem().toString());
                    body.put("is_active", cbActive.isChecked());
                    if (!pass.isEmpty()) body.put("password", pass);

                    if (existing == null) {
                        body.put("username", uname);
                        repo.registerUser(body).observe(this, res -> {
                            if (res != null && res.status == Resource.Status.SUCCESS) {
                                Toast.makeText(this, "User created", Toast.LENGTH_SHORT).show();
                                loadUsers();
                            } else if (res != null && res.status == Resource.Status.ERROR) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                            }
                        });
                    } else {
                        repo.updateUser(existing.id, body).observe(this, res -> {
                            if (res != null && res.status == Resource.Status.SUCCESS) {
                                Toast.makeText(this, "User updated", Toast.LENGTH_SHORT).show();
                                loadUsers();
                            } else if (res != null && res.status == Resource.Status.ERROR) {
                                Toast.makeText(this, res.message, Toast.LENGTH_LONG).show();
                            }
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    class StaffAdapter extends RecyclerView.Adapter<StaffAdapter.VH> {
        @NonNull
        @Override
        public VH onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            return new VH(ItemPersonCardBinding.inflate(LayoutInflater.from(parent.getContext()), parent, false));
        }

        @Override
        public void onBindViewHolder(@NonNull VH h, int position) {
            UserDto u = users.get(position);
            h.b.tvPersonName.setText(u.fullName + " (@" + u.username + ")");
            h.b.tvPersonMeta.setText(
                    "Role: " + (u.role != null ? u.role.toUpperCase(Locale.ROOT) : "STAFF")
                            + "  •  Status: " + (u.isActive ? "Active" : "Inactive")
                            + (u.phone != null ? "\nPhone: " + u.phone : "")
            );
            h.b.btnDeletePerson.setVisibility(View.GONE);
            h.b.btnEditPerson.setOnClickListener(v -> showUserDialog(u));
        }

        @Override
        public int getItemCount() {
            return users.size();
        }

        class VH extends RecyclerView.ViewHolder {
            final ItemPersonCardBinding b;
            VH(ItemPersonCardBinding b) { super(b.getRoot()); this.b = b; }
        }
    }
}
