import type { AppSupabaseClient } from "@/data/supabase/database.types";
import type { PushNotificationPayload } from "@/pwa/push-payload";
import {
  recordPushFailure,
  recordPushSuccess,
  removePushSubscription,
  tracksFailures,
  type PushSubscriptionRow,
} from "./push-subscriptions";
import { isExpiredPushSubscription, sendWebPush } from "./web-push-sender";

export type DeviceDelivery = {
  device: PushSubscriptionRow;
  // "removed": la suscripción caducó (404/410) o acumuló demasiados fallos y
  // se ha borrado.
  outcome: "accepted" | "failed" | "removed";
};

// Envía a todos los dispositivos a la vez: uno lento (5 s como mucho) no
// retrasa a los demás. Una suscripción caducada (404/410) se borra; otros
// fallos se cuentan y, repetidos (MAX_PUSH_FAILURES), también la borran. Lo
// usan el cron de avisos y el aviso de la cuenta de recibos.
export async function deliverToDevices(
  admin: AppSupabaseClient,
  devices: PushSubscriptionRow[],
  payload: PushNotificationPayload,
  { ttlSeconds, now }: { ttlSeconds: number; now: Date },
): Promise<DeviceDelivery[]> {
  const results = await Promise.allSettled(
    devices.map((device) => sendWebPush(device, payload, { ttlSeconds })),
  );
  const deliveries: DeviceDelivery[] = [];

  for (const [index, result] of results.entries()) {
    const device = devices[index];
    if (result.status === "fulfilled") {
      await recordPushSuccess(admin, device, now);
      if (tracksFailures(device)) device.failure_count = 0;
      deliveries.push({ device, outcome: "accepted" });
      continue;
    }

    const removed = isExpiredPushSubscription(result.reason)
      ? await removePushSubscription(admin, device.endpoint)
      : (await recordPushFailure(admin, device, now)) === "removed";
    deliveries.push({ device, outcome: removed ? "removed" : "failed" });
  }

  return deliveries;
}
