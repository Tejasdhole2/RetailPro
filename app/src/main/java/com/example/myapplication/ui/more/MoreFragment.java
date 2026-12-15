package com.example.myapplication.ui.more;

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
import androidx.fragment.app.Fragment;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.databinding.FragmentMoreBinding;
import java.util.Locale;
import com.example.myapplication.ui.auth.LoginActivity;
import com.example.myapplication.ui.billing.BillsHistoryActivity;
import com.example.myapplication.ui.customers.CustomersActivity;
import com.example.myapplication.ui.inventory.InventoryActivity;
import com.example.myapplication.ui.operations.AuditLogsActivity;
import com.example.myapplication.ui.operations.ExpensesActivity;
import com.example.myapplication.ui.operations.ReturnsActivity;
import com.example.myapplication.ui.operations.StaffActivity;
import com.example.myapplication.ui.operations.WarrantiesActivity;
import com.example.myapplication.ui.suppliers.SuppliersActivity;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import java.util.HashMap;
import java.util.Map;

public class MoreFragment extends Fragment {
    private FragmentMoreBinding binding;
    private SessionManager session;
    private RetailRepository repo;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
        binding = FragmentMoreBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);
        session = new SessionManager(requireContext());
        repo = new RetailRepository(requireContext());
        refreshProfileHeader();

        binding.btnEditProfile.setOnClickListener(v -> showEditProfileDialog());

        binding.btnNavWarranties.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), WarrantiesActivity.class)));
        binding.btnNavReturns.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ReturnsActivity.class)));
        binding.btnNavExpenses.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), ExpensesActivity.class)));

        binding.btnNavInventory.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), InventoryActivity.class)));
        binding.btnNavCustomers.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), CustomersActivity.class)));
        binding.btnNavSuppliers.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SuppliersActivity.class)));
        binding.btnNavBillsHistory.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), BillsHistoryActivity.class)));
        binding.btnNavActivityHistory.setVisibility(session.isAdmin() ? View.VISIBLE : View.GONE);
        binding.btnNavActivityHistory.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), AuditLogsActivity.class)));
        binding.btnNavStaff.setVisibility(session.isAdmin() ? View.VISIBLE : View.GONE);
        binding.btnNavStaff.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), StaffActivity.class)));
        binding.btnNavSettings.setOnClickListener(v ->
                startActivity(new Intent(requireContext(), SettingsActivity.class)));

        binding.btnLogout.setOnClickListener(v ->
                new AlertDialog.Builder(requireContext())
                        .setTitle("Log Out?")
                        .setMessage("Are you sure you want to log out of RetailPro Electricals?")
                        .setPositiveButton("Log Out", (d, w) -> {
                            repo.notifyLogoutAsync();
                            repo.clearMasterCachesAsync();
                            session.clearSession();
                            Intent intent = new Intent(requireContext(), LoginActivity.class);
                            intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                        })
                        .setNegativeButton("Cancel", null)
                        .show());
    }

    private void refreshProfileHeader() {
        binding.tvProfileName.setText(session.getFullName());
        binding.tvProfileRole.setText("@" + session.getUsername() + "  •  " + session.getShopName()
                + " (" + session.getRole().toUpperCase(Locale.ROOT) + ")");
    }

    private void showEditProfileDialog() {
        LinearLayout box = new LinearLayout(requireContext());
        box.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (18 * getResources().getDisplayMetrics().density);
        box.setPadding(pad, pad, pad, pad);

        EditText etName = new EditText(requireContext());
        etName.setHint("Full Name");
        etName.setText(session.getFullName());
        box.addView(etName);

        EditText etPhone = new EditText(requireContext());
        etPhone.setHint("Phone (used for password reset)");
        etPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        etPhone.setText(session.getPhone());
        box.addView(etPhone);

        EditText etEmail = new EditText(requireContext());
        etEmail.setHint("Email");
        etEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        etEmail.setText(session.getEmail());
        box.addView(etEmail);

        new AlertDialog.Builder(requireContext())
                .setTitle("Edit Profile")
                .setView(box)
                .setPositiveButton("Save", (d, w) -> {
                    Map<String, Object> body = new HashMap<>();
                    body.put("full_name", etName.getText().toString().trim());
                    body.put("phone", etPhone.getText().toString().trim());
                    body.put("email", etEmail.getText().toString().trim());
                    repo.updateProfile(body).observe(getViewLifecycleOwner(), res -> {
                        if (res == null || res.status == Resource.Status.LOADING) return;
                        if (res.status == Resource.Status.SUCCESS) {
                            refreshProfileHeader();
                            Toast.makeText(requireContext(), "Profile updated", Toast.LENGTH_SHORT).show();
                        } else if (res.message != null) {
                            Toast.makeText(requireContext(), res.message, Toast.LENGTH_LONG).show();
                        }
                    });
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
