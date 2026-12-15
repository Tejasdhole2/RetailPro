package com.example.myapplication;

import android.content.Intent;
import android.os.Bundle;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;
import com.example.myapplication.data.repository.RetailRepository;
import com.example.myapplication.data.sync.SyncManager;
import com.example.myapplication.databinding.ActivityMainBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.ui.auth.LoginActivity;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;

public class MainActivity extends BaseActivity {
    private ActivityMainBinding binding;
    private NavController navController;
    private SessionManager sessionManager;
    private RetailRepository repository;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SessionManager(this);
        if (!sessionManager.isLoggedIn()) {
            startActivity(new Intent(this, LoginActivity.class));
            finish();
            return;
        }

        repository = new RetailRepository(this);
        SyncManager.getInstance().startNetworkMonitoring(this);
        SyncManager.getInstance().syncAsync(this, false);

        // Automatically verify/restore session with cloud (refreshing JWT transparently if needed)
        repository.getProfile().observe(this, res -> {
            if (res != null && res.status == Resource.Status.SUCCESS && res.data != null) {
                sessionManager.updateProfileCache(res.data);
                if (binding != null) {
                    String roleLabel = sessionManager.isAdmin() ? "Admin" : "Staff";
                    binding.topAppBar.setSubtitle(sessionManager.getFullName() + " (" + roleLabel + ")");
                }
            }
        });

        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
            return insets;
        });

        String roleLabel = sessionManager.isAdmin() ? "Admin" : "Staff";
        binding.topAppBar.setTitle(R.string.app_name);
        binding.topAppBar.setSubtitle(sessionManager.getFullName() + " (" + roleLabel + ")");
        binding.topAppBar.inflateMenu(R.menu.top_app_bar_menu);
        binding.topAppBar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_help) {
                showQuickHelpDialog();
                return true;
            }
            return false;
        });

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.navHostFragment);
        if (navHostFragment != null) {
            navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.bottomNavigation, navController);
            navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
                if (destination.getLabel() != null) {
                    binding.topAppBar.setTitle(destination.getLabel());
                }
            });
        }
    }

    public void navigateToTab(int menuItemId) {
        if (binding != null) {
            binding.bottomNavigation.setSelectedItemId(menuItemId);
        }
    }

    public void showQuickHelpDialog() {
        new androidx.appcompat.app.AlertDialog.Builder(this)
                .setTitle("How to Use RetailPro")
                .setMessage(
                        "1. Add Products:\n"
                                + "   Go to Products tab and tap '+ Add Product'. Enter the Name, Selling Price, and Stock. Barcodes are created automatically!\n\n"
                                + "2. Create a Bill:\n"
                                + "   Go to 'New Bill'. Type any product name to add it manually, OR tap 'Scan Barcode' to scan with the camera.\n\n"
                                + "3. Save & Print Receipt:\n"
                                + "   Choose Cash/UPI/Card, tap 'Complete Bill & Save', then view, share, or print the PDF invoice.\n\n"
                                + "4. Manage Stock & Customers:\n"
                                + "   Tap 'More' for Inventory Stock-In, Customers, Suppliers, Past Bills, and Settings."
                )
                .setPositiveButton("Got It", null)
                .show();
    }
}
