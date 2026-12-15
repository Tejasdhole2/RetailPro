package com.example.myapplication.ui.auth;

import android.content.Intent;
import android.os.Bundle;
import android.text.InputType;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.LinearLayout;
import android.widget.Toast;
import androidx.appcompat.app.AlertDialog;
import androidx.lifecycle.ViewModelProvider;
import com.example.myapplication.MainActivity;
import com.example.myapplication.R;
import com.example.myapplication.data.remote.ApiErrorClassifier;
import com.example.myapplication.data.sync.ConnectionStatus;
import com.example.myapplication.data.sync.ConnectionStatusManager;
import com.example.myapplication.databinding.ActivityLoginBinding;
import com.example.myapplication.ui.BaseActivity;
import com.example.myapplication.util.Resource;
import com.example.myapplication.util.SessionManager;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import java.util.HashMap;
import java.util.Map;

public class LoginActivity extends BaseActivity {
    private static final String KEY_SAVED_USERNAME = "saved_username";

    private ActivityLoginBinding binding;
    private AuthViewModel viewModel;
    private SessionManager sessionManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        sessionManager = new SessionManager(this);
        if (sessionManager.isLoggedIn()) {
            goToMain();
            return;
        }

        binding = ActivityLoginBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        if (savedInstanceState != null) {
            String prevUser = savedInstanceState.getString(KEY_SAVED_USERNAME, "");
            if (!prevUser.isEmpty()) {
                binding.etUsername.setText(prevUser);
            }
        } else if (!sessionManager.getLastUsername().isEmpty()) {
            binding.etUsername.setText(sessionManager.getLastUsername());
        }

        viewModel = new ViewModelProvider(this).get(AuthViewModel.class);

        ConnectionStatusManager.getInstance().getStatus().observe(this, this::renderConnectionStatus);
        ConnectionStatusManager.getInstance().checkHealthAsync(this, true);

        binding.tvConnectionStatus.setOnClickListener(v -> retryConnectionAndMaybeLogin(false));
        binding.btnRetryConnection.setOnClickListener(v -> retryConnectionAndMaybeLogin(true));

        binding.btnSignIn.setOnClickListener(v -> attemptLogin());
        binding.etPassword.setOnEditorActionListener((v, actionId, event) -> {
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                attemptLogin();
                return true;
            }
            return false;
        });

        binding.btnSetupOwner.setOnClickListener(v -> startOwnerSetupFlow());
        binding.btnForgotPassword.setOnClickListener(v -> showForgotPasswordDialog());
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        if (binding != null && binding.etUsername.getText() != null) {
            outState.putString(KEY_SAVED_USERNAME, binding.etUsername.getText().toString().trim());
        }
    }

    private void retryConnectionAndMaybeLogin(boolean retrySignInIfFilled) {
        binding.layoutConnectionNotice.setVisibility(View.GONE);
        ConnectionStatusManager.getInstance().checkHealthAsync(this, true);
        if (retrySignInIfFilled) {
            String username = binding.etUsername.getText() != null ? binding.etUsername.getText().toString().trim() : "";
            String password = binding.etPassword.getText() != null ? binding.etPassword.getText().toString() : "";
            if (!username.isEmpty() && !password.isEmpty()) {
                attemptLogin();
            }
        }
    }

    private void renderConnectionStatus(ConnectionStatus status) {
        if (binding == null || status == null) return;
        binding.progressConnectionCheck.setVisibility(status.isChecking ? View.VISIBLE : View.GONE);
        if (status.isChecking) {
            binding.tvConnectionStatus.setText("Checking connection...");
            binding.tvConnectionStatus.setBackgroundResource(R.drawable.bg_badge_amber);
            binding.tvConnectionStatus.setTextColor(getColor(R.color.rp_warning));
            return;
        }
        switch (status.state) {
            case CONNECTED:
                binding.tvConnectionStatus.setText("Connected");
                binding.tvConnectionStatus.setBackgroundResource(R.drawable.bg_badge_success);
                binding.tvConnectionStatus.setTextColor(getColor(R.color.rp_success));
                if (binding.layoutConnectionNotice.getVisibility() == View.VISIBLE) {
                    binding.layoutConnectionNotice.setVisibility(View.GONE);
                }
                break;
            case SYNCHRONIZING:
                binding.tvConnectionStatus.setText("Synchronizing...");
                binding.tvConnectionStatus.setBackgroundResource(R.drawable.bg_badge_amber);
                binding.tvConnectionStatus.setTextColor(getColor(R.color.rp_warning));
                break;
            case OFFLINE:
                binding.tvConnectionStatus.setText("Offline • Tap to Retry");
                binding.tvConnectionStatus.setBackgroundResource(R.drawable.bg_badge_error);
                binding.tvConnectionStatus.setTextColor(getColor(R.color.rp_error));
                break;
            case CONNECTION_ERROR:
            default:
                binding.tvConnectionStatus.setText("Connection Error • Tap to Retry");
                binding.tvConnectionStatus.setBackgroundResource(R.drawable.bg_badge_amber);
                binding.tvConnectionStatus.setTextColor(getColor(R.color.rp_warning));
                break;
        }
    }

    private void attemptLogin() {
        String username = binding.etUsername.getText() != null ? binding.etUsername.getText().toString().trim() : "";
        String password = binding.etPassword.getText() != null ? binding.etPassword.getText().toString() : "";

        if (username.isEmpty() || password.isEmpty()) {
            showCredentialError("Please enter both username and password.");
            return;
        }

        sessionManager.setLastUsername(username);
        binding.tvError.setVisibility(View.GONE);
        binding.layoutConnectionNotice.setVisibility(View.GONE);

        viewModel.login(username, password).observe(this, resource -> {
            if (resource == null) return;
            if (resource.status == Resource.Status.LOADING) {
                setLoading(true);
            } else if (resource.status == Resource.Status.SUCCESS) {
                setLoading(false);
                goToMain();
            } else {
                setLoading(false);
                String msg = resource.message;
                if (ApiErrorClassifier.isConnectionUnavailableMessage(msg)) {
                    showConnectionNotice();
                } else {
                    showCredentialError(msg != null ? msg : "Sign in failed.");
                }
            }
        });
    }

    private void setLoading(boolean loading) {
        binding.progressLogin.setVisibility(loading ? View.VISIBLE : View.GONE);
        binding.btnSignIn.setEnabled(!loading);
        binding.btnRetryConnection.setEnabled(!loading);
    }

    private void showCredentialError(String message) {
        binding.layoutConnectionNotice.setVisibility(View.GONE);
        binding.tvError.setText(ApiErrorClassifier.stripPrefix(message));
        binding.tvError.setVisibility(View.VISIBLE);
    }

    private void showConnectionNotice() {
        binding.tvError.setVisibility(View.GONE);
        binding.tvConnectionNoticeTitle.setText(ApiErrorClassifier.TITLE_CONNECTION_UNAVAILABLE);
        binding.tvConnectionNoticeBody.setText(ApiErrorClassifier.BODY_DATA_SAFE);
        binding.layoutConnectionNotice.setVisibility(View.VISIBLE);
    }

    private void startOwnerSetupFlow() {
        binding.tvError.setVisibility(View.GONE);
        binding.layoutConnectionNotice.setVisibility(View.GONE);
        viewModel.getSetupStatus().observe(this, resource -> {
            if (resource == null) return;
            if (resource.status == Resource.Status.LOADING) {
                setLoading(true);
            } else if (resource.status == Resource.Status.SUCCESS && resource.data != null) {
                setLoading(false);
                boolean needsSetup = Boolean.TRUE.equals(resource.data.get("needs_setup"));
                if (needsSetup) {
                    Intent reg = new Intent(this, RegisterShopActivity.class);
                    reg.putExtra(RegisterShopActivity.EXTRA_FIRST_OWNER, true);
                    startActivity(reg);
                } else {
                    new AlertDialog.Builder(this)
                            .setTitle("Register Electrical Shop")
                            .setMessage("Would you like to register a new electrical shop account on RetailPro Cloud?")
                            .setPositiveButton("Register New Shop", (d, w) -> {
                                Intent reg = new Intent(this, RegisterShopActivity.class);
                                reg.putExtra(RegisterShopActivity.EXTRA_FIRST_OWNER, false);
                                startActivity(reg);
                            })
                            .setNegativeButton("Sign In Instead", null)
                            .show();
                }
            } else {
                setLoading(false);
                if (ApiErrorClassifier.isConnectionUnavailableMessage(resource.message)) {
                    showConnectionNotice();
                } else {
                    showCredentialError(resource.message != null
                            ? resource.message
                            : ApiErrorClassifier.TITLE_CONNECTION_UNAVAILABLE);
                }
            }
        });
    }

    private void showForgotPasswordDialog() {
        LinearLayout container = new LinearLayout(this);
        container.setOrientation(LinearLayout.VERTICAL);
        int pad = (int) (16 * getResources().getDisplayMetrics().density);
        container.setPadding(pad, pad / 2, pad, pad / 2);

        TextInputLayout uLayout = new TextInputLayout(this);
        uLayout.setHint("Username");
        TextInputEditText etUser = new TextInputEditText(this);
        if (binding.etUsername.getText() != null) {
            etUser.setText(binding.etUsername.getText().toString().trim());
        }
        uLayout.addView(etUser);
        container.addView(uLayout);

        TextInputLayout cLayout = new TextInputLayout(this);
        cLayout.setHint("Registered Phone or Email");
        TextInputEditText etContact = new TextInputEditText(this);
        cLayout.addView(etContact);
        container.addView(cLayout);

        TextInputLayout pLayout = new TextInputLayout(this);
        pLayout.setHint("New Password (min 6 chars)");
        TextInputEditText etNewPass = new TextInputEditText(this);
        etNewPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        pLayout.addView(etNewPass);
        container.addView(pLayout);

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Reset Password")
                .setMessage("Verify your username and registered phone/email (or shop contact) to set a new password.")
                .setView(container)
                .setPositiveButton("Reset Password", null)
                .setNegativeButton("Cancel", null)
                .create();

        dlg.setOnShowListener(d -> dlg.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String u = etUser.getText() != null ? etUser.getText().toString().trim() : "";
            String c = etContact.getText() != null ? etContact.getText().toString().trim() : "";
            String p = etNewPass.getText() != null ? etNewPass.getText().toString() : "";
            if (u.isEmpty() || c.isEmpty() || p.length() < 6) {
                Toast.makeText(this, "Fill all fields with a 6+ character password.", Toast.LENGTH_SHORT).show();
                return;
            }
            Map<String, Object> body = new HashMap<>();
            body.put("username", u);
            body.put("contact", c);
            body.put("new_password", p);
            dlg.dismiss();
            viewModel.forgotPassword(body).observe(this, res -> {
                if (res == null) return;
                if (res.status == Resource.Status.LOADING) {
                    setLoading(true);
                } else {
                    setLoading(false);
                    if (res.status == Resource.Status.SUCCESS) {
                        Toast.makeText(this, "Password reset! Please sign in.", Toast.LENGTH_LONG).show();
                        binding.etUsername.setText(u);
                        binding.etPassword.setText("");
                    } else if (ApiErrorClassifier.isConnectionUnavailableMessage(res.message)) {
                        showConnectionNotice();
                    } else {
                        showCredentialError(res.message != null ? res.message : "Password reset failed.");
                    }
                }
            });
        }));
        dlg.show();
    }

    private void goToMain() {
        startActivity(new Intent(this, MainActivity.class));
        finish();
    }
}
