package com.diamon.ptc.pro;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.diamon.ptc.BillingManager;
import com.diamon.ptc.R;
import com.diamon.ptc.ads.RewardedAdManager;

/**
 * Diálogo modal de C PIC Compiler Pro.
 *
 * <p>Ofrece las dos vías de acceso, en este orden:</p>
 * <ol>
 *   <li>Ver un anuncio recompensado y activar el pase gratuito de 15 minutos.</li>
 *   <li>Comprar Pro de por vida mediante Google Play Billing.</li>
 * </ol>
 * <p>Los dos botones van seguidos, sin texto intermedio, para que la elección
 * sea directa.</p>
 *
 * <p>Si el usuario ya compró Pro de por vida, el diálogo de compra no se
 * muestra: la app informa del estado permanente.</p>
 */
public final class ProAccessDialog {

    private static final int COLOR_BG = 0xFF141821;
    private static final int COLOR_CARD = 0xFF1E2430;
    private static final int COLOR_CARD_STROKE = 0xFF303A4A;
    private static final int COLOR_ACCENT_CYAN = 0xFF00B0FF;
    private static final int COLOR_ACCENT_GOLD = 0xFFFFB300;
    private static final int COLOR_TEXT_PRIMARY = 0xFFFFFFFF;
    private static final int COLOR_TEXT_SECONDARY = 0xFFB0B8C4;
    private static final int COLOR_CHECK = 0xFF00E676;

    private ProAccessDialog() {
    }

    /**
     * Muestra el diálogo Pro.
     *
     * @param activity      actividad host.
     * @param billing       gestor de Google Play Billing (puede ser null).
     * @param passManager   gestor del pase de 15 minutos.
     * @param rewardedAds   gestor del video recompensado.
     * @param onProUnlocked acción a ejecutar cuando se desbloquea Pro.
     */
    public static void show(@NonNull Activity activity,
                            @Nullable BillingManager billing,
                            @NonNull ProPassManager passManager,
                            @Nullable RewardedAdManager rewardedAds,
                            @Nullable Runnable onProUnlocked) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }

        if (billing != null && billing.isAdsRemoved()) {
            showLifetimeStatus(activity);
            if (onProUnlocked != null) {
                onProUnlocked.run();
            }
            return;
        }

        if (billing != null && !billing.isProductAvailable()) {
            billing.refreshProducts();
        }
        if (rewardedAds != null) {
            rewardedAds.preload();
        }

        float density = activity.getResources().getDisplayMetrics().density;

        ScrollView scrollView = new ScrollView(activity);
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20, density), dp(18, density), dp(20, density), dp(14, density));
        root.setBackgroundColor(COLOR_BG);

        TextView title = new TextView(activity);
        title.setText(R.string.pro_title);
        title.setTextSize(22);
        title.setTypeface(null, Typeface.BOLD);
        title.setTextColor(COLOR_ACCENT_GOLD);
        title.setGravity(Gravity.CENTER);
        root.addView(title);

        TextView subtitle = new TextView(activity);
        subtitle.setText(R.string.pro_subtitle);
        subtitle.setTextSize(13);
        subtitle.setTextColor(COLOR_TEXT_SECONDARY);
        subtitle.setGravity(Gravity.CENTER);
        subtitle.setPadding(0, dp(6, density), 0, dp(14, density));
        root.addView(subtitle);

        if (passManager.hasActivePass()) {
            TextView passStatus = new TextView(activity);
            passStatus.setText(activity.getString(
                    R.string.pro_pass_active, passManager.getRemainingMinutes()));
            passStatus.setTextSize(13);
            passStatus.setTypeface(null, Typeface.BOLD);
            passStatus.setTextColor(COLOR_ACCENT_CYAN);
            passStatus.setGravity(Gravity.CENTER);
            passStatus.setPadding(0, 0, 0, dp(12, density));
            root.addView(passStatus);
        }

        LinearLayout card = new LinearLayout(activity);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16, density), dp(14, density), dp(16, density), dp(14, density));
        GradientDrawable cardBackground = new GradientDrawable();
        cardBackground.setColor(COLOR_CARD);
        cardBackground.setCornerRadius(dp(12, density));
        cardBackground.setStroke(dp(1, density), COLOR_CARD_STROKE);
        card.setBackground(cardBackground);

        String[] features = new String[]{
                activity.getString(R.string.pro_feature_ads),
                activity.getString(R.string.pro_feature_agent),
                activity.getString(R.string.pro_feature_lifetime)
        };
        for (String feature : features) {
            LinearLayout row = new LinearLayout(activity);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, dp(4, density), 0, dp(4, density));

            TextView check = new TextView(activity);
            check.setText("✓");
            check.setTextSize(15);
            check.setTypeface(null, Typeface.BOLD);
            check.setTextColor(COLOR_CHECK);
            check.setPadding(0, 0, dp(8, density), 0);

            TextView label = new TextView(activity);
            label.setText(feature);
            label.setTextSize(13);
            label.setTextColor(COLOR_TEXT_PRIMARY);

            row.addView(check);
            row.addView(label);
            card.addView(row);
        }
        root.addView(card);

        View spacer = new View(activity);
        spacer.setMinimumHeight(dp(16, density));
        root.addView(spacer);

        AlertDialog dialog = new AlertDialog.Builder(activity).setView(scrollView).create();

        Button rewardButton = new Button(activity);
        rewardButton.setText(R.string.pro_btn_watch_rewarded);
        rewardButton.setTextSize(14);
        rewardButton.setTypeface(null, Typeface.BOLD);
        rewardButton.setTextColor(Color.WHITE);
        GradientDrawable rewardBackground = new GradientDrawable();
        rewardBackground.setColor(COLOR_ACCENT_CYAN);
        rewardBackground.setCornerRadius(dp(8, density));
        rewardButton.setBackground(rewardBackground);
        rewardButton.setPadding(dp(12, density), dp(12, density), dp(12, density), dp(12, density));
        rewardButton.setOnClickListener(view -> {
            if (rewardedAds == null) {
                Toast.makeText(activity, R.string.pro_rewarded_unavailable, Toast.LENGTH_SHORT).show();
                return;
            }
            rewardButton.setEnabled(false);
            rewardButton.setText(R.string.pro_btn_loading_rewarded);
            rewardedAds.show(activity, new RewardedAdManager.ShowCallback() {
                @Override
                public void onUserEarnedReward() {
                    passManager.activatePass();
                    Toast.makeText(activity, R.string.pro_pass_activated, Toast.LENGTH_LONG).show();
                    if (onProUnlocked != null) {
                        onProUnlocked.run();
                    }
                    dialog.dismiss();
                }

                @Override
                public void onAdDismissed() {
                    restoreRewardButton();
                }

                @Override
                public void onUnavailable(@Nullable String message) {
                    restoreRewardButton();
                    Toast.makeText(activity, R.string.pro_rewarded_unavailable,
                            Toast.LENGTH_SHORT).show();
                }

                private void restoreRewardButton() {
                    rewardButton.setEnabled(true);
                    rewardButton.setText(R.string.pro_btn_watch_rewarded);
                }
            });
        });
        root.addView(rewardButton);

        View buttonSpacer = new View(activity);
        buttonSpacer.setMinimumHeight(dp(10, density));
        root.addView(buttonSpacer);

        Button buyButton = new Button(activity);
        String price = billing == null ? null : billing.getFormattedPrice();
        if (price == null || price.trim().isEmpty()) {
            price = activity.getString(R.string.pro_buy_fallback_price);
        }
        buyButton.setText(activity.getString(R.string.pro_btn_buy_lifetime, price));
        buyButton.setTextSize(14);
        buyButton.setTypeface(null, Typeface.BOLD);
        buyButton.setTextColor(0xFF1E1E2E);
        GradientDrawable buyBackground = new GradientDrawable();
        buyBackground.setColor(COLOR_ACCENT_GOLD);
        buyBackground.setCornerRadius(dp(8, density));
        buyButton.setBackground(buyBackground);
        buyButton.setPadding(dp(12, density), dp(12, density), dp(12, density), dp(12, density));
        buyButton.setOnClickListener(view -> {
            if (billing == null) {
                Toast.makeText(activity, R.string.pro_billing_unavailable, Toast.LENGTH_SHORT).show();
                return;
            }
            if (!billing.isProductAvailable()) {
                billing.refreshProducts();
                Toast.makeText(activity, R.string.pro_billing_unavailable, Toast.LENGTH_SHORT).show();
                return;
            }
            if (billing.launchPurchaseFlow(activity)) {
                dialog.dismiss();
            } else {
                Toast.makeText(activity, R.string.pro_billing_unavailable, Toast.LENGTH_SHORT).show();
            }
        });
        root.addView(buyButton);

        com.google.android.material.button.MaterialButton cancelButton =
                new com.google.android.material.button.MaterialButton(activity, null,
                        com.google.android.material.R.attr.materialButtonOutlinedStyle);
        cancelButton.setText(R.string.pro_cancel);
        cancelButton.setTextSize(13);
        cancelButton.setTextColor(COLOR_TEXT_SECONDARY);
        cancelButton.setMinHeight(dp(48, density));
        cancelButton.setCornerRadius(dp(10, density));
        cancelButton.setStrokeWidth(Math.max(1, dp(1, density)));
        cancelButton.setStrokeColor(android.content.res.ColorStateList.valueOf(COLOR_CARD_STROKE));
        cancelButton.setBackgroundTintList(
                android.content.res.ColorStateList.valueOf(COLOR_CARD));
        LinearLayout.LayoutParams cancelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        cancelParams.topMargin = dp(10, density);
        cancelButton.setLayoutParams(cancelParams);
        cancelButton.setOnClickListener(view -> dialog.dismiss());
        root.addView(cancelButton);

        scrollView.addView(root);
        dialog.show();
        if (dialog.getWindow() != null) {
            int width = (int) (activity.getResources().getDisplayMetrics().widthPixels * 0.94f);
            dialog.getWindow().setLayout(width, LinearLayout.LayoutParams.WRAP_CONTENT);
            dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        }
    }

    /** Informa del estado Pro permanente sin ofrecer la compra otra vez. */
    public static void showLifetimeStatus(@NonNull Activity activity) {
        if (activity.isFinishing() || activity.isDestroyed()) {
            return;
        }
        new AlertDialog.Builder(activity)
                .setTitle(R.string.pro_title)
                .setMessage(R.string.pro_lifetime_message)
                .setPositiveButton(R.string.pro_close, null)
                .show();
    }

    private static int dp(int value, float density) {
        return Math.round(value * density);
    }
}
