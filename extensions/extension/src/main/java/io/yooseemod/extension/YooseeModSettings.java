package io.yooseemod.extension;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

/**
 * Runtime settings store and in-app Settings dialog for Yoosee Morphe Mod.
 *
 * Uses SharedPreferences ("morphe_yoosee_mod") so every patch can be toggled
 * directly inside Yoosee's Settings screen (SettingFrag).
 */
public final class YooseeModSettings {
    private static final String PREFS_NAME = "morphe_yoosee_mod";
    private static final String ROW_TAG = "morphe_yoosee_mod_row";

    public static final String KEY_BLOCK_ADS = "block_ads";
    public static final String KEY_BLOCK_REWARD_ADS = "block_reward_ads";
    public static final String KEY_HIDE_PROMO_BANNERS = "hide_promo_banners";
    public static final String KEY_HIDE_PROMO_POPUPS = "hide_promo_popups";
    public static final String KEY_HIDE_H5_MALL = "hide_h5_mall";
    public static final String KEY_HIDE_FREE_AD_BTN = "hide_free_ad_btn";
    public static final String KEY_BLOCK_AD_TRACKING = "block_ad_tracking";
    public static final String KEY_BLOCK_SENSORS_TRACKING = "block_sensors_tracking";
    public static final String KEY_FAST_START = "fast_start";
    public static final String KEY_BLOCK_BG_TRACKING = "block_bg_tracking";

    // GwellAdType.INTEGRAL_INCENTIVE_AD_TYPE.value == 6
    private static final int AD_TYPE_REWARDED = 6;

    private static volatile Context appContext;

    private YooseeModSettings() {
    }

    public static void init(Context context) {
        if (context == null) {
            return;
        }
        Context applicationContext = context.getApplicationContext();
        appContext = applicationContext != null ? applicationContext : context;
    }

    private static SharedPreferences getPrefs(Context context) {
        Context ctx = context != null ? context : appContext;
        if (ctx == null) {
            return null;
        }
        return ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
    }

    private static boolean getBool(String key, boolean defaultValue) {
        SharedPreferences prefs = getPrefs(null);
        if (prefs == null) {
            return defaultValue;
        }
        return prefs.getBoolean(key, defaultValue);
    }

    public static boolean isBlockAds() {
        return getBool(KEY_BLOCK_ADS, true);
    }

    public static boolean isBlockRewardAds() {
        return getBool(KEY_BLOCK_REWARD_ADS, false);
    }

    public static boolean isHidePromoBanners() {
        return getBool(KEY_HIDE_PROMO_BANNERS, true);
    }

    public static boolean isHidePromoPopups() {
        return getBool(KEY_HIDE_PROMO_POPUPS, true);
    }

    public static boolean isHideH5Mall() {
        return getBool(KEY_HIDE_H5_MALL, true);
    }

    public static boolean isHideFreeAdButton() {
        return getBool(KEY_HIDE_FREE_AD_BTN, true);
    }

    public static boolean isBlockAdTracking() {
        return getBool(KEY_BLOCK_AD_TRACKING, true);
    }

    public static boolean isBlockSensorsTracking() {
        return getBool(KEY_BLOCK_SENSORS_TRACKING, true);
    }

    public static boolean isFastStart() {
        return getBool(KEY_FAST_START, true);
    }

    public static boolean isBlockBgTracking() {
        return getBool(KEY_BLOCK_BG_TRACKING, true);
    }

    /**
     * Returns true when both ad blocking and fast startup are enabled,
     * allowing GwAdSdk.init() to be skipped safely (zero third-party ad SDK startup).
     */
    public static boolean shouldSkipAdSdkInit() {
        return isBlockAds() && isFastStart();
    }

    /**
     * Checks whether a given GwellAdType numeric value should be blocked.
     * Rewarded video ads (value = 6) are controlled separately from banner/splash ads.
     */
    public static boolean shouldBlockAdType(int adTypeValue) {
        if (adTypeValue == AD_TYPE_REWARDED) {
            return isBlockRewardAds();
        }
        return isBlockAds();
    }

    /**
     * Helper called by FreeAdButton constructor hook.
     */
    public static void applyFreeAdButtonVisibility(View button) {
        if (button == null) {
            return;
        }
        init(button.getContext());
        if (isHideFreeAdButton()) {
            button.setVisibility(View.GONE);
        }
    }

    /**
     * Injects a "Cài đặt Yoosee Mod" entry into SettingFrag next to center_about
     * and attaches a long-press shortcut on the settings gear icon (sys_set).
     */
    public static void injectSettingsEntry(
            final Context context,
            final View centerAboutView,
            final View llMallView,
            final View sysSetView
    ) {
        if (context == null) {
            return;
        }
        init(context);

        // Apply Mall visibility immediately based on preference.
        if (llMallView != null && isHideH5Mall()) {
            llMallView.setVisibility(View.GONE);
        }

        // Fallback shortcut: long-press the gear icon in Settings to open Mod Settings.
        if (sysSetView != null) {
            sysSetView.setOnLongClickListener(new View.OnLongClickListener() {
                @Override
                public boolean onLongClick(View v) {
                    showSettingsDialog(context);
                    return true;
                }
            });
        }

        if (centerAboutView == null) {
            return;
        }

        if (!(centerAboutView.getParent() instanceof ViewGroup)) {
            return;
        }

        ViewGroup parent = (ViewGroup) centerAboutView.getParent();
        if (parent.findViewWithTag(ROW_TAG) != null) {
            return;
        }

        // Only inject cleanly as a row inside LinearLayout containers.
        if (!(parent instanceof LinearLayout)) {
            return;
        }

        LinearLayout row = buildSettingsRow(context);
        row.setTag(ROW_TAG);
        row.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                showSettingsDialog(context);
            }
        });

        int aboutIndex = parent.indexOfChild(centerAboutView);
        if (aboutIndex >= 0) {
            parent.addView(row, aboutIndex);
        } else {
            parent.addView(row);
        }
    }

    private static LinearLayout buildSettingsRow(Context context) {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackgroundColor(Color.WHITE);

        int padH = dp(context, 16);
        int padV = dp(context, 14);
        row.setPadding(padH, padV, padH, padV);

        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        );
        rowParams.topMargin = dp(context, 1);
        rowParams.bottomMargin = dp(context, 1);
        row.setLayoutParams(rowParams);

        TextView title = new TextView(context);
        title.setText("Cài đặt Yoosee Mod");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        title.setTextColor(Color.parseColor("#222222"));
        title.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1.0f
        );
        title.setLayoutParams(titleParams);

        TextView subtitle = new TextView(context);
        subtitle.setText("Morphe ▸");
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setTextColor(Color.parseColor("#007AFF"));

        row.addView(title);
        row.addView(subtitle);
        return row;
    }

    public static void showSettingsDialog(final Context context) {
        if (context == null) {
            return;
        }
        init(context);

        final SharedPreferences prefs = getPrefs(context);
        if (prefs == null) {
            return;
        }

        final String[] keys = new String[]{
                KEY_BLOCK_ADS,
                KEY_BLOCK_REWARD_ADS,
                KEY_HIDE_PROMO_BANNERS,
                KEY_HIDE_PROMO_POPUPS,
                KEY_HIDE_H5_MALL,
                KEY_HIDE_FREE_AD_BTN,
                KEY_BLOCK_AD_TRACKING,
                KEY_BLOCK_SENSORS_TRACKING,
                KEY_FAST_START,
                KEY_BLOCK_BG_TRACKING
        };

        final String[] labels = new String[]{
                "Chặn quảng cáo (Splash & Banner)",
                "Chặn video thưởng (Rewarded Ad)",
                "Ẩn banner khuyến mãi & icon nổi",
                "Chặn popup quảng bá (AI, Cộng đồng, Quà)",
                "Ẩn tab H5 / Mall",
                "Ẩn nút \"Bỏ quảng cáo\" (FreeAdButton)",
                "Chặn gửi thống kê quảng cáo",
                "Chặn tracking SensorsData",
                "Khởi động nhanh (bỏ nạp SDK quảng cáo)",
                "Chặn tracking nền (Firebase & Bugly)"
        };

        final boolean[] checked = new boolean[]{
                prefs.getBoolean(KEY_BLOCK_ADS, true),
                prefs.getBoolean(KEY_BLOCK_REWARD_ADS, false),
                prefs.getBoolean(KEY_HIDE_PROMO_BANNERS, true),
                prefs.getBoolean(KEY_HIDE_PROMO_POPUPS, true),
                prefs.getBoolean(KEY_HIDE_H5_MALL, true),
                prefs.getBoolean(KEY_HIDE_FREE_AD_BTN, true),
                prefs.getBoolean(KEY_BLOCK_AD_TRACKING, true),
                prefs.getBoolean(KEY_BLOCK_SENSORS_TRACKING, true),
                prefs.getBoolean(KEY_FAST_START, true),
                prefs.getBoolean(KEY_BLOCK_BG_TRACKING, true)
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(context);
        builder.setTitle("Cài đặt Yoosee Mod (Morphe)");
        builder.setMultiChoiceItems(labels, checked, new DialogInterface.OnMultiChoiceClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which, boolean isChecked) {
                checked[which] = isChecked;
            }
        });

        builder.setPositiveButton("Lưu", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                SharedPreferences.Editor editor = prefs.edit();
                for (int i = 0; i < keys.length; i++) {
                    editor.putBoolean(keys[i], checked[i]);
                }
                editor.apply();
                Toast.makeText(
                        context,
                        "Đã lưu! Khởi động lại app để áp dụng đầy đủ.",
                        Toast.LENGTH_SHORT
                ).show();
            }
        });

        builder.setNeutralButton("Menu Debug", new DialogInterface.OnClickListener() {
            @Override
            public void onClick(DialogInterface dialog, int which) {
                openDebugActivity(context);
            }
        });

        builder.setNegativeButton("Đóng", null);

        if (context instanceof Activity) {
            Activity activity = (Activity) context;
            if (!activity.isFinishing() && !activity.isDestroyed()) {
                builder.show();
            }
        } else {
            builder.show();
        }
    }

    private static void openDebugActivity(Context context) {
        try {
            Class<?> debugCls = Class.forName("com.jwkj.impl_debug.ComposeDebugActivity");
            Intent intent = new Intent(context, debugCls);
            if (!(context instanceof Activity)) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            }
            context.startActivity(intent);
        } catch (Throwable t) {
            Toast.makeText(context, "Không mở được menu Debug: " + t.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private static int dp(Context context, int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP,
                value,
                context.getResources().getDisplayMetrics()
        ));
    }
}
