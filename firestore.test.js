const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function tsNow(offsetMs = -2000) {
  return new Date(Date.now() + offsetMs);
}

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated user: cannot read or write /users or any user subcollections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").where("userId", "==", ALICE_UID).get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("scheduleBlocks").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("goalNodes").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("settings").doc("main").set({
      userId: ALICE_UID,
      streakDays: 0,
      earnedUsd: 0,
      bedtimeMins: 1440,
      locationName: "Tehran, IR",
      weeklyHolidaysCsv: "FRIDAY",
      streakDailyRequirement: 3,
      waterMaxLiters: 2.5,
      caffeineMax: 4,
      cigMax: 5,
      defaultGoalTreeSeeded: true,
      defaultScheduleSeeded: true,
      createdAt: tsNow(),
      updatedAt: tsNow(),
    })
  );
});

test("UserProfile: owner create, partial update, filtered list succeed; cross-user & invalid mutations fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = tsNow(-5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      username: "Alice_Sketch",
      authProvider: "google",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).get());
  await assertSucceeds(
    aliceDb.collection("users").where("userId", "==", ALICE_UID).get()
  );
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      username: "Alice_Updated",
      updatedAt: tsNow(-1000),
    })
  );

  await assertSucceeds(
    bobDb.collection("users").doc(BOB_UID).set({
      userId: BOB_UID,
      username: "Bob_Sketch",
      authProvider: "password",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).update({
      authProvider: "google",
      updatedAt: tsNow(-1000),
    })
  );

  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      username: "Hijacked",
      updatedAt: tsNow(-1000),
    })
  );
  await assertFails(bobDb.collection("users").get());
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: tsNow(-500),
      updatedAt: tsNow(-500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      username: "Alice_2",
      isAdmin: true,
      updatedAt: tsNow(-500),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      username: "Alice_3",
      updatedAt: tsNow(+60000),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      username: "Al",
      updatedAt: tsNow(-500),
    })
  );
});

test("Subcollections isolation & lifecycle: Alice and Bob have strictly isolated settings, dayMetrics, blocks, activities, goals, and goal tree", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceRoot = aliceDb.collection("users").doc(ALICE_UID);
  const bobRoot = bobDb.collection("users").doc(BOB_UID);
  const bobReadingAlice = bobDb.collection("users").doc(ALICE_UID);
  const created = tsNow(-5000);

  // Empty collection list succeeds for owner, fails for other user
  await assertSucceeds(aliceRoot.collection("scheduleBlocks").get());
  await assertSucceeds(aliceRoot.collection("goalNodes").get());
  await assertFails(bobReadingAlice.collection("scheduleBlocks").get());
  await assertFails(bobReadingAlice.collection("goalNodes").get());
  await assertFails(bobReadingAlice.collection("dayMetrics").get());

  // 1. Settings
  await assertSucceeds(
    aliceRoot.collection("settings").doc("main").set({
      userId: ALICE_UID,
      streakDays: 2,
      earnedUsd: 12.5,
      bedtimeMins: 1440,
      locationName: "Tehran, IR",
      weeklyHolidaysCsv: "FRIDAY",
      streakDailyRequirement: 3,
      waterMaxLiters: 2.5,
      caffeineMax: 4,
      cigMax: 5,
      defaultGoalTreeSeeded: true,
      defaultScheduleSeeded: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    bobRoot.collection("settings").doc("main").set({
      userId: BOB_UID,
      streakDays: 0,
      earnedUsd: 5.0,
      bedtimeMins: 1380,
      locationName: "Tehran, IR",
      weeklyHolidaysCsv: "THURSDAY,FRIDAY",
      streakDailyRequirement: 2,
      waterMaxLiters: 3.0,
      caffeineMax: 3,
      cigMax: 2,
      defaultGoalTreeSeeded: true,
      defaultScheduleSeeded: true,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(bobReadingAlice.collection("settings").doc("main").get());
  await assertFails(
    bobReadingAlice.collection("settings").doc("main").update({
      earnedUsd: 999,
      updatedAt: tsNow(-1000),
    })
  );

  // 2. DayMetrics
  await assertSucceeds(
    aliceRoot.collection("dayMetrics").doc("2026-12-15").set({
      userId: ALICE_UID,
      dateKey: "2026-12-15",
      calories: 500,
      proteinGrams: 40,
      waterLiters: 1.5,
      waterMaxLiters: 2.5,
      caffeineCount: 1,
      caffeineMax: 4,
      cigCount: 0,
      cigMax: 5,
      activeQuickLogIdsCsv: "cig,caffeine,water",
      habitCountsCsv: "",
      createdAt: created,
      updatedAt: created,
    })
  );
  // Mismatched dateKey vs docId rejected
  await assertFails(
    aliceRoot.collection("dayMetrics").doc("2026-12-15").set({
      userId: ALICE_UID,
      dateKey: "2026-12-16",
      calories: 0,
      proteinGrams: 0,
      waterLiters: 0,
      waterMaxLiters: 2.5,
      caffeineCount: 0,
      caffeineMax: 4,
      cigCount: 0,
      cigMax: 5,
      activeQuickLogIdsCsv: "cig",
      habitCountsCsv: "",
      createdAt: created,
      updatedAt: created,
    })
  );

  // 3. ScheduleBlocks (large unsigned ARGB long e.g. 0xFF8DA4D0 = 4287472848)
  await assertSucceeds(
    aliceRoot.collection("scheduleBlocks").doc("2026-12-15_am-1").set({
      userId: ALICE_UID,
      dateKey: "2026-12-15",
      periodName: "AM",
      startTime: "06:45",
      endTime: "07:45",
      label: "Language",
      fillHex: 4287472848,
      iconKey: "book",
      completed: false,
      sortOrder: 0,
      executionStatus: "SCHEDULED",
      focusElapsedMs: 0,
      focusPaused: false,
      startPromptSent: false,
      endPromptSent: false,
      manualFocus: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("scheduleBlocks").doc("2026-12-15_am-1").update({
      executionStatus: "IN_PROGRESS",
      focusStartedAtMillis: 1700000000000,
      startPromptSent: true,
      updatedAt: tsNow(-1000),
    })
  );
  await assertFails(
    bobReadingAlice.collection("scheduleBlocks").doc("2026-12-15_am-1").delete()
  );

  // 4. UpcomingActivities
  await assertSucceeds(
    aliceRoot.collection("upcomingActivities").doc("2026-12-15_act-1").set({
      userId: ALICE_UID,
      dateKey: "2026-12-15",
      title: "Language (06:45)",
      durationLabel: "1h",
      progressFraction: 0.5,
      fillHex: 4287472848,
      iconKey: "book",
      completed: false,
      linkedBlockId: "2026-12-15_am-1",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // 5. Goals
  await assertSucceeds(
    aliceRoot.collection("goals").doc("goal-1").set({
      userId: ALICE_UID,
      title: "Music",
      percent: 70,
      fillHex: 4293246051,
      iconKey: "music",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // 6. GoalNodes, GoalActivities, ScheduledActivities
  await assertSucceeds(
    aliceRoot.collection("goalNodes").doc("default-goal-work").set({
      userId: ALICE_UID,
      title: "Work",
      level: 1,
      fillHex: 4284255464,
      iconKey: "iconify:lucide:briefcase",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  // Colon inside docId is rejected by isValidId
  await assertFails(
    aliceRoot.collection("goalNodes").doc("google:alice::default-goal-work").set({
      userId: ALICE_UID,
      title: "Work",
      level: 1,
      fillHex: 4284255464,
      iconKey: "iconify:lucide:briefcase",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("goalActivities").doc("gact-1").set({
      userId: ALICE_UID,
      title: "Ship Firestore Isolation",
      goalId: "default-goal-work",
      description: "Scope all user data by UID",
      status: "IN_PROGRESS",
      fillHex: 4284255464,
      iconKey: "iconify:lucide:briefcase",
      defaultDurationMins: 45,
      archived: false,
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("goalActivities").doc("gact-2").set({
      userId: ALICE_UID,
      title: "Active Goal Tree activity",
      goalId: "default-goal-work",
      description: "",
      status: "ACTIVE",
      fillHex: 4284255464,
      iconKey: "iconify:lucide:briefcase",
      defaultDurationMins: 30,
      archived: false,
      sortOrder: 1,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("scheduledActivities").doc("sa-1").set({
      userId: ALICE_UID,
      activityId: "gact-1",
      date: "2026-12-15",
      startTime: "09:00",
      endTime: "09:45",
      linkedBlockBaseId: "2026-12-15_goal-sched-1",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Delete succeeds for Alice on her own docs
  await assertSucceeds(
    aliceRoot.collection("scheduleBlocks").doc("2026-12-15_am-1").delete()
  );
  await assertSucceeds(
    aliceRoot.collection("scheduledActivities").doc("sa-1").delete()
  );
});
