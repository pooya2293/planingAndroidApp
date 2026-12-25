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

test("Legacy data import: owner can create and update all 8 user subcollections safely; invalid legacy fields & cross-user import fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceRoot = aliceDb.collection("users").doc(ALICE_UID);
  const bobTargetAlice = bobDb.collection("users").doc(ALICE_UID);
  const created = tsNow(-5000);
  const updated = tsNow(-1000);

  // Seed initial cloud doc for settings/main and one goalNode (simulating post-login ensureSeeded)
  await assertSucceeds(
    aliceRoot.collection("settings").doc("main").set({
      userId: ALICE_UID,
      streakDays: 0,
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
    aliceRoot.collection("goalNodes").doc("default-goal-work").set({
      userId: ALICE_UID,
      title: "Work",
      level: 1,
      fillHex: 0xFF5C8CE8,
      iconKey: "iconify:lucide:briefcase",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Updating existing doc without violating immutable fields succeeds
  await assertSucceeds(
    aliceRoot.collection("goalNodes").doc("default-goal-work").update({
      title: "Work",
      level: 1,
      fillHex: 0xFF5C8CE8,
      iconKey: "iconify:lucide:briefcase",
      sortOrder: 0,
      updatedAt: updated,
    })
  );

  // Unsanitized legacy fields (POSTPONED executionStatus, empty optional ID, negative fillHex) fail rules
  await assertFails(
    aliceRoot.collection("scheduleBlocks").doc("2026-12-10_bad-1").set({
      userId: ALICE_UID,
      dateKey: "2026-12-10",
      periodName: "AM",
      startTime: "08:00",
      endTime: "09:00",
      label: "Legacy Task",
      fillHex: 0xFF8ABCE2,
      iconKey: "code",
      completed: false,
      sortOrder: 0,
      executionStatus: "POSTPONED",
      focusElapsedMs: 0,
      focusPaused: false,
      startPromptSent: false,
      endPromptSent: false,
      manualFocus: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceRoot.collection("goalNodes").doc("goalnode-bad-fill").set({
      userId: ALICE_UID,
      title: "Negative Color",
      level: 1,
      fillHex: -1,
      iconKey: "book",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    aliceRoot.collection("upcomingActivities").doc("act-bad-link").set({
      userId: ALICE_UID,
      dateKey: "2026-12-10",
      title: "Empty Linked Block",
      durationLabel: "1h",
      progressFraction: 0.5,
      fillHex: 0xFF8ABCE2,
      iconKey: "book",
      completed: false,
      linkedBlockId: "",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Importing normalized legacy items under Alice's UID succeeds across all collections
  await assertSucceeds(
    aliceRoot.collection("dayMetrics").doc("2026-12-10").set({
      userId: ALICE_UID,
      dateKey: "2026-12-10",
      calories: 1800,
      proteinGrams: 110,
      waterLiters: 2.0,
      waterMaxLiters: 2.5,
      caffeineCount: 2,
      caffeineMax: 4,
      cigCount: 0,
      cigMax: 5,
      activeQuickLogIdsCsv: "cig,caffeine,water",
      habitCountsCsv: "",
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("scheduleBlocks").doc("2026-12-10_custom-1-am").set({
      userId: ALICE_UID,
      dateKey: "2026-12-10",
      periodName: "AM",
      startTime: "08:00",
      endTime: "09:00",
      label: "Legacy Deep Work",
      fillHex: 0xFF8ABCE2,
      iconKey: "code",
      completed: true,
      sortOrder: 0,
      executionStatus: "COMPLETED",
      focusElapsedMs: 3600000,
      focusPaused: false,
      startPromptSent: true,
      endPromptSent: true,
      manualFocus: false,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("upcomingActivities").doc("act-2026-12-10_custom-1").set({
      userId: ALICE_UID,
      dateKey: "2026-12-10",
      title: "Legacy Deep Work (08:00)",
      durationLabel: "1h",
      progressFraction: 1.0,
      fillHex: 0xFF8ABCE2,
      iconKey: "code",
      completed: true,
      linkedBlockId: "2026-12-10_custom-1-am",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("goalNodes").doc("goalnode-legacy-1").set({
      userId: ALICE_UID,
      title: "Side Project",
      parentGoalId: "default-goal-work",
      level: 2,
      fillHex: 0xFF5C8CE8,
      iconKey: "iconify:lucide:rocket",
      sortOrder: 4,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("goalActivities").doc("gact-legacy-1").set({
      userId: ALICE_UID,
      title: "Imported Goal Activity",
      goalId: "goalnode-legacy-1",
      description: "Imported from local storage",
      status: "ACTIVE",
      fillHex: 0xFF5C8CE8,
      iconKey: "iconify:lucide:rocket",
      defaultDurationMins: 45,
      archived: false,
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    aliceRoot.collection("scheduledActivities").doc("sa-legacy-1").set({
      userId: ALICE_UID,
      activityId: "gact-legacy-1",
      date: "2026-12-10",
      startTime: "10:00",
      endTime: "10:45",
      linkedBlockBaseId: "2026-12-10_goal-sched-1",
      createdAt: created,
      updatedAt: created,
    })
  );

  // Bob cannot import/write into Alice's UID path
  await assertFails(
    bobTargetAlice.collection("goalNodes").doc("goalnode-legacy-2").set({
      userId: ALICE_UID,
      title: "Hijacked",
      level: 1,
      fillHex: 0xFF5C8CE8,
      iconKey: "book",
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertFails(
    bobTargetAlice.collection("goalActivities").doc("gact-legacy-2").set({
      userId: BOB_UID,
      title: "Hijacked Activity",
      goalId: "default-goal-work",
      description: "",
      status: "ACTIVE",
      fillHex: 0xFF5C8CE8,
      iconKey: "book",
      defaultDurationMins: 30,
      archived: false,
      sortOrder: 0,
      createdAt: created,
      updatedAt: created,
    })
  );
});

test("Settings sleepTrackingStartMins and sleepConfirmMins: create, legacy doc update, read, and invalid bounds enforcement", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceSettings = aliceDb.collection("users").doc(ALICE_UID).collection("settings").doc("main");
  const bobSettings = bobDb.collection("users").doc(BOB_UID).collection("settings").doc("main");
  const created = tsNow(-5000);

  // Create settings WITH sleepTrackingStartMins (default 1320 = 22:00) and sleepConfirmMins (default 180 = 03:00)
  await assertSucceeds(
    aliceSettings.set({
      userId: ALICE_UID,
      streakDays: 3,
      earnedUsd: 12.5,
      bedtimeMins: 1440,
      sleepTrackingStartMins: 1320,
      sleepConfirmMins: 180,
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

  // Update sleepTrackingStartMins (23:15 = 1395) and sleepConfirmMins (04:00 = 240)
  await assertSucceeds(
    aliceSettings.update({
      sleepTrackingStartMins: 1395,
      sleepConfirmMins: 240,
      updatedAt: tsNow(-1000),
    })
  );

  // Legacy settings doc WITHOUT sleepTrackingStartMins or sleepConfirmMins can be created and upgraded via update
  await assertSucceeds(
    bobSettings.set({
      userId: BOB_UID,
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
      createdAt: created,
      updatedAt: created,
    })
  );
  await assertSucceeds(
    bobSettings.update({
      streakDays: 0,
      earnedUsd: 0,
      bedtimeMins: 1440,
      sleepTrackingStartMins: 1320,
      sleepConfirmMins: 180,
      locationName: "Tehran, IR",
      weeklyHolidaysCsv: "FRIDAY",
      streakDailyRequirement: 3,
      waterMaxLiters: 2.5,
      caffeineMax: 4,
      cigMax: 5,
      defaultGoalTreeSeeded: true,
      defaultScheduleSeeded: true,
      updatedAt: tsNow(-1000),
    })
  );

  // Read back succeeds for owner, fails for other user
  await assertSucceeds(aliceSettings.get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("settings").doc("main").get());

  // Out-of-range sleepTrackingStartMins and sleepConfirmMins rejected
  await assertFails(
    aliceSettings.update({
      sleepTrackingStartMins: 1440,
      updatedAt: tsNow(-500),
    })
  );
  await assertFails(
    aliceSettings.update({
      sleepTrackingStartMins: -15,
      updatedAt: tsNow(-500),
    })
  );
  await assertFails(
    aliceSettings.update({
      sleepConfirmMins: 1440,
      updatedAt: tsNow(-500),
    })
  );
  await assertFails(
    aliceSettings.update({
      sleepConfirmMins: -15,
      updatedAt: tsNow(-500),
    })
  );
});

test("SleepRecords: owner CRUD, list, and strict cross-user isolation succeed; invalid records fail", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const aliceSleep = aliceDb.collection("users").doc(ALICE_UID).collection("sleepRecords");
  const created = tsNow(-5000);
  const bedtime = 1766185200000;
  const wake = bedtime + 8 * 60 * 60 * 1000;

  // Unauthenticated cannot list or write
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("sleepRecords").get());

  // Empty list succeeds for owner, fails for other user
  await assertSucceeds(aliceSleep.get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sleepRecords").get());

  // Valid create with optional detectedAlarmEpochMs omitted
  await assertSucceeds(
    aliceSleep.doc("sleep_2026-12-20").set({
      userId: ALICE_UID,
      dateKey: "2026-12-20",
      bedtimeEpochMs: bedtime,
      wakeEpochMs: wake,
      durationMinutes: 480,
      source: "SCREEN_INACTIVITY_FALLBACK",
      confidence: "MEDIUM",
      userEdited: false,
      updatedAtEpochMs: wake,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Valid update with detectedAlarmEpochMs and user edit
  await assertSucceeds(
    aliceSleep.doc("sleep_2026-12-20").update({
      source: "USER_EDITED",
      confidence: "HIGH",
      detectedAlarmEpochMs: wake,
      userEdited: true,
      updatedAtEpochMs: wake + 1000,
      updatedAt: tsNow(-1000),
    })
  );

  // Invalid wake < bedtime rejected
  await assertFails(
    aliceSleep.doc("sleep_2026-12-21").set({
      userId: ALICE_UID,
      dateKey: "2026-12-21",
      bedtimeEpochMs: wake,
      wakeEpochMs: bedtime,
      durationMinutes: 0,
      source: "USER_EDITED",
      confidence: "HIGH",
      userEdited: true,
      updatedAtEpochMs: wake,
      createdAt: created,
      updatedAt: created,
    })
  );

  // Cross-user read/update/delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("sleepRecords").doc("sleep_2026-12-20").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sleepRecords").doc("sleep_2026-12-20").update({
      durationMinutes: 10,
      updatedAt: tsNow(-500),
    })
  );
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("sleepRecords").doc("sleep_2026-12-20").delete()
  );

  // Owner delete succeeds
  await assertSucceeds(aliceSleep.doc("sleep_2026-12-20").delete());
});
