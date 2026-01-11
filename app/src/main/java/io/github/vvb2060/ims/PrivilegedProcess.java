package io.github.vvb2060.ims;

import android.app.IActivityManager;
import android.app.Instrumentation;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.os.PersistableBundle;
import android.os.ServiceManager;
import android.system.Os;
import android.telephony.CarrierConfigManager;
import android.telephony.SubscriptionManager;
import android.util.Log;

import java.util.List;

import rikka.shizuku.ShizukuBinderWrapper;

public class PrivilegedProcess extends Instrumentation {

    private static final String PREFS_NAME = "ims_config";

    @Override
    public void onCreate(Bundle arguments) {
        Log.i("PrivilegedProcess", "onCreate called");

        // 等待 Shizuku binder 准备好
        int maxRetries = 50; // 最多等待 5 秒
        for (int i = 0; i < maxRetries; i++) {
            if (rikka.shizuku.Shizuku.pingBinder()) {
                Log.i("PrivilegedProcess", "Shizuku binder is ready");
                break;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                break;
            }
        }

        try {
            overrideConfig();
            Log.i("PrivilegedProcess", "overrideConfig completed successfully");
        } catch (Exception e) {
            Log.e("PrivilegedProcess", "Failed to override config", e);
        }
        finish(0, new Bundle());
    }

    private void overrideConfig() throws Exception {
        Log.i("PrivilegedProcess", "overrideConfig started");
        var binder = ServiceManager.getService(Context.ACTIVITY_SERVICE);
        var am = IActivityManager.Stub.asInterface(new ShizukuBinderWrapper(binder));
        Log.i("PrivilegedProcess", "Starting shell permission delegation");
        am.startDelegateShellPermissionIdentity(Os.getuid(), null);
        try {
            var cm = getContext().getSystemService(CarrierConfigManager.class);
            var sm = getContext().getSystemService(SubscriptionManager.class);
            var values = getConfig(getContext());

            SharedPreferences prefs = getContext().getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            // Persisted value is slot selection (0/1) or ALL, not a raw subId.
            int selectedSimOption = SubscriptionUtils.normalizeSelection(
                prefs.getInt("selected_subid", SubscriptionUtils.SELECTION_SIM_SLOT_1));

            List<Integer> subIds = SubscriptionUtils.resolveTargetSubIds(sm, selectedSimOption);
            if (subIds.isEmpty()) {
                Log.w("PrivilegedProcess", "No valid target subIds resolved, skipping override");
                return;
            }

            for (var subId : subIds) {
                Log.i("PrivilegedProcess", "Processing resolved SubId: " + subId);
                var bundle = cm.getConfigForSubId(subId, "vvb2060_config_version");
                int currentVersion = bundle.getInt("vvb2060_config_version", 0);
                Log.i("PrivilegedProcess", "Current version: " + currentVersion + ", BuildConfig: " + BuildConfig.VERSION_CODE);

                if (currentVersion != BuildConfig.VERSION_CODE) {
                    values.putInt("vvb2060_config_version", BuildConfig.VERSION_CODE);
                    // 使用反射调用 overrideConfig
                    try {
                        cm.getClass().getMethod("overrideConfig", int.class, PersistableBundle.class)
                            .invoke(cm, subId, values);
                        Log.i("PrivilegedProcess", "Applied config (2-param) to SubId: " + subId);
                    } catch (NoSuchMethodException e) {
                        // 如果不存在两参数方法，尝试三参数方法
                        cm.getClass().getMethod("overrideConfig", int.class, PersistableBundle.class, boolean.class)
                            .invoke(cm, subId, values, false);
                        Log.i("PrivilegedProcess", "Applied config (3-param) to SubId: " + subId);
                    }
                } else {
                    Log.i("PrivilegedProcess", "Config already up-to-date for SubId: " + subId);
                }
            }
        } finally {
            am.stopDelegateShellPermissionIdentity();
            Log.i("PrivilegedProcess", "Stopped shell permission delegation");
        }
    }

    private static PersistableBundle getConfig(Context context) {
        // 读取用户配置
        SharedPreferences prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        boolean enableVoLTE = prefs.getBoolean("volte", true);
        boolean enableVoWiFi = prefs.getBoolean("vowifi", true);
        boolean enableVT = prefs.getBoolean("vt", true);
        boolean enableVoNR = prefs.getBoolean("vonr", true);
        boolean enableCrossSIM = prefs.getBoolean("cross_sim", true);
        boolean enableUT = prefs.getBoolean("ut", true);
        boolean enable5GNR = prefs.getBoolean("5g_nr", true);

        var bundle = new PersistableBundle();

        // VoLTE 配置
        if (enableVoLTE) {
            bundle.putBoolean(CarrierConfigManager.KEY_CARRIER_VOLTE_AVAILABLE_BOOL, true);
            bundle.putBoolean(CarrierConfigManager.KEY_EDITABLE_ENHANCED_4G_LTE_BOOL, true);
            bundle.putBoolean(CarrierConfigManager.KEY_HIDE_ENHANCED_4G_LTE_BOOL, false);
            bundle.putBoolean(CarrierConfigManager.KEY_HIDE_LTE_PLUS_DATA_ICON_BOOL, false);
        }

        // VT (视频通话) 配置
        if (enableVT) {
            bundle.putBoolean(CarrierConfigManager.KEY_CARRIER_VT_AVAILABLE_BOOL, true);
        }

        // UT 补充服务配置
        if (enableUT) {
            bundle.putBoolean(CarrierConfigManager.KEY_CARRIER_SUPPORTS_SS_OVER_UT_BOOL, true);
        }

        // 跨 SIM 通话配置
        if (enableCrossSIM) {
            bundle.putBoolean(CarrierConfigManager.KEY_CARRIER_CROSS_SIM_IMS_AVAILABLE_BOOL, true);
            bundle.putBoolean(CarrierConfigManager.KEY_ENABLE_CROSS_SIM_CALLING_ON_OPPORTUNISTIC_DATA_BOOL, true);
        }

        // VoWiFi 配置
        if (enableVoWiFi) {
            bundle.putBoolean(CarrierConfigManager.KEY_CARRIER_WFC_IMS_AVAILABLE_BOOL, true);
            bundle.putBoolean(CarrierConfigManager.KEY_CARRIER_WFC_SUPPORTS_WIFI_ONLY_BOOL, true);
            bundle.putBoolean(CarrierConfigManager.KEY_EDITABLE_WFC_MODE_BOOL, true);
            bundle.putBoolean(CarrierConfigManager.KEY_EDITABLE_WFC_ROAMING_MODE_BOOL, true);
            // KEY_SHOW_WIFI_CALLING_ICON_IN_STATUS_BAR_BOOL
            bundle.putBoolean("show_wifi_calling_icon_in_status_bar_bool", true);
            // KEY_WFC_SPN_FORMAT_IDX_INT
            bundle.putInt("wfc_spn_format_idx_int", 6);
        }

        // VoNR (5G 语音) 配置
        if (enableVoNR) {
            bundle.putBoolean(CarrierConfigManager.KEY_VONR_ENABLED_BOOL, true);
            bundle.putBoolean(CarrierConfigManager.KEY_VONR_SETTING_VISIBILITY_BOOL, true);
        }

        // 5G NR 配置
        if (enable5GNR) {
            bundle.putIntArray(CarrierConfigManager.KEY_CARRIER_NR_AVAILABILITIES_INT_ARRAY,
                    new int[]{CarrierConfigManager.CARRIER_NR_AVAILABILITY_NSA,
                            CarrierConfigManager.CARRIER_NR_AVAILABILITY_SA});
            bundle.putIntArray(CarrierConfigManager.KEY_5G_NR_SSRSRP_THRESHOLDS_INT_ARRAY,
                    // Boundaries: [-140 dBm, -44 dBm]
                    new int[]{
                            -128, /* SIGNAL_STRENGTH_POOR */
                            -118, /* SIGNAL_STRENGTH_MODERATE */
                            -108, /* SIGNAL_STRENGTH_GOOD */
                            -98,  /* SIGNAL_STRENGTH_GREAT */
                    });
        }

        return bundle;
    }
}
