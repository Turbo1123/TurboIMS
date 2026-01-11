package io.github.vvb2060.ims;

import android.telephony.SubscriptionInfo;
import android.telephony.SubscriptionManager;
import android.util.Log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class SubscriptionUtils {

    static final int SELECTION_SIM_SLOT_1 = 0;
    static final int SELECTION_SIM_SLOT_2 = 1;
    static final int SELECTION_ALL = -1;

    private static final String TAG = "SubscriptionUtils";

    private SubscriptionUtils() {
        // no-op
    }

    static int normalizeSelection(int storedSelection) {
        if (storedSelection == SELECTION_ALL) {
            return SELECTION_ALL;
        }
        // Legacy values stored as subId-like 1/2 map to slot 0/1.
        if (storedSelection == 2) {
            return SELECTION_SIM_SLOT_2;
        }
        if (storedSelection == 1) {
            return SELECTION_SIM_SLOT_1;
        }
        if (storedSelection == SELECTION_SIM_SLOT_1 || storedSelection == SELECTION_SIM_SLOT_2) {
            return storedSelection;
        }
        return SELECTION_SIM_SLOT_1;
    }

    static List<Integer> resolveTargetSubIds(SubscriptionManager sm, int selection) {
        // Resolve UI selection (slot/all) into active/selectable subIds, skipping invalid/archived entries.
        List<SubscriptionRecord> selectable = toRecords(getSelectableSubscriptionInfoList(sm));
        List<SubscriptionRecord> active = toRecords(sm.getActiveSubscriptionInfoList());
        List<Integer> resolved = resolveTargetSubIds(selectable, active, selection);
        Log.i(TAG, "Resolved target subIds: " + resolved);
        return resolved;
    }

    static List<Integer> resolveTargetSubIds(List<SubscriptionRecord> selectable,
                                             List<SubscriptionRecord> active,
                                             int selection) {
        List<Integer> resolved = new ArrayList<>();
        if (selection == SELECTION_ALL) {
            List<SubscriptionRecord> source = isNullOrEmpty(selectable) ? active : selectable;
            for (SubscriptionRecord record : source) {
                addIfValid(resolved, record);
            }
            return resolved;
        }

        SubscriptionRecord target = findBySlot(active, selection);
        if (target == null) {
            target = findBySlot(selectable, selection);
        }
        addIfValid(resolved, target);
        return resolved;
    }

    private static void addIfValid(List<Integer> resolved, SubscriptionRecord record) {
        if (record == null) {
            return;
        }
        if (record.slotIndex == SubscriptionManager.INVALID_SIM_SLOT_INDEX) {
            return;
        }
        if (!SubscriptionManager.isValidSubscriptionId(record.subId)) {
            return;
        }
        if (!resolved.contains(record.subId)) {
            resolved.add(record.subId);
        }
    }

    private static SubscriptionRecord findBySlot(List<SubscriptionRecord> records, int slotIndex) {
        if (records == null) {
            return null;
        }
        for (SubscriptionRecord record : records) {
            if (record.slotIndex == slotIndex) {
                return record;
            }
        }
        return null;
    }

    private static boolean isNullOrEmpty(List<?> list) {
        return list == null || list.isEmpty();
    }

    private static List<SubscriptionRecord> toRecords(List<SubscriptionInfo> infos) {
        if (infos == null) {
            return Collections.emptyList();
        }
        List<SubscriptionRecord> records = new ArrayList<>(infos.size());
        for (SubscriptionInfo info : infos) {
            if (info == null) {
                continue;
            }
            records.add(new SubscriptionRecord(info.getSubscriptionId(), info.getSimSlotIndex()));
        }
        return records;
    }

    private static List<SubscriptionInfo> getSelectableSubscriptionInfoList(SubscriptionManager sm) {
        try {
            Object result = sm.getClass().getMethod("getSelectableSubscriptionInfoList").invoke(sm);
            if (result instanceof List<?>) {
                @SuppressWarnings("unchecked")
                List<SubscriptionInfo> infos = (List<SubscriptionInfo>) result;
                return infos;
            }
        } catch (ReflectiveOperationException e) {
            Log.w(TAG, "Selectable subscription list not available, falling back to active only", e);
        }
        return Collections.emptyList();
    }

    static final class SubscriptionRecord {
        final int subId;
        final int slotIndex;

        SubscriptionRecord(int subId, int slotIndex) {
            this.subId = subId;
            this.slotIndex = slotIndex;
        }
    }
}
