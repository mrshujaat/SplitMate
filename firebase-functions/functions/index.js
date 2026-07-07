/**
 * SplitMate push fan-out.
 * Watches groups/{gid}/events — every event doc written by the app is sent
 * as an FCM push to the group's topic ("g_<driveFileId>"), which every
 * member's phone subscribes to. Deploy with: firebase deploy --only functions
 */
const { onDocumentCreated } = require("firebase-functions/v2/firestore");
const admin = require("firebase-admin");
admin.initializeApp();

exports.notifyGroup = onDocumentCreated(
  "groups/{gid}/events/{eventId}",
  async (event) => {
    const data = event.data && event.data.data();
    if (!data || !data.topic) return;
    await admin.messaging().send({
      topic: data.topic,
      data: {
        title: String(data.title || "SplitMate"),
        body: String(data.body || ""),
        senderEmail: String(data.senderEmail || ""),
        type: String(data.type || "info"),
      },
      android: { priority: "high" },
    });
    // Keep the events collection from growing forever.
    await event.data.ref.delete().catch(() => {});
  }
);
