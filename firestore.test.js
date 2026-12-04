const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_scholar_123";
const BOB_UID = "bob_scholar_456";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

function validProfilePayload(uid, now) {
  return {
    userId: uid,
    displayName: "Alice",
    email: "alice@example.edu",
    educationLevel: "HIGH_SCHOOL",
    subjects: ["Mathematics", "Physics"],
    explanationStyle: "STEP_BY_STEP",
    xpPoints: 0,
    scholarLevel: 1,
    currentStreak: 1,
    longestStreak: 1,
    lastStudyDate: "2026-12-03",
    totalSolved: 0,
    totalQuizzesCompleted: 0,
    unlockedBadges: [],
    reminderEnabled: false,
    reminderHour: 19,
    reminderMinute: 0,
    onboardingCompleted: true,
    createdAt: now,
    updatedAt: now,
  };
}

function validQuestionPayload(uid, now) {
  return {
    userId: uid,
    subject: "Mathematics",
    promptText: "Solve 2x + 6 = 14",
    hasPhoto: false,
    problemSummary: "Linear equation in one variable",
    answerMarkdown: "Subtract 6 from both sides to get 2x = 8, then divide by 2.",
    steps: ["Subtract 6 from both sides: 2x = 8", "Divide by 2: x = 4"],
    formulas: ["ax + b = c => x = (c - b) / a"],
    finalAnswer: "x = 4",
    explanationStyle: "STEP_BY_STEP",
    bookmarked: false,
    xpAwarded: 25,
    dayKey: "2026-12-03",
    createdAt: now,
    updatedAt: now,
  };
}

function validChatMessagePayload(uid, now) {
  return {
    userId: uid,
    sessionId: "session_default",
    role: "model",
    subject: "Physics",
    text: "Newton's second law states F = m * a.",
    hasImage: false,
    steps: ["Identify mass m", "Identify acceleration a", "Multiply F = m * a"],
    formulas: ["F = m * a"],
    finalAnswer: "F = m * a",
    bookmarked: false,
    createdAt: now,
    updatedAt: now,
  };
}

function validQuizAttemptPayload(uid, now) {
  return {
    userId: uid,
    subject: "Mathematics",
    topic: "Quadratic Equations",
    educationLevel: "HIGH_SCHOOL",
    totalQuestions: 5,
    correctCount: 4,
    xpEarned: 80,
    dayKey: "2026-12-03",
    createdAt: now,
    updatedAt: now,
  };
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

test("Unauthenticated users are denied across all collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const now = new Date(Date.now() - 2000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now))
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("questions").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("chatMessages").get()
  );
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("quizAttempts").get()
  );
});

test("User profile: owner create, action updates, and cross-user isolation", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  // Create valid profile
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set(validProfilePayload(ALICE_UID, now))
  );

  // Reject ghost field on create
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set({
      ...validProfilePayload(BOB_UID, now),
      isAdmin: true,
    })
  );

  // Reject future timestamp
  await assertFails(
    bobDb.collection("users").doc(BOB_UID).set(
      validProfilePayload(BOB_UID, new Date(Date.now() + 60000))
    )
  );

  // Action 1: Profile update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      educationLevel: "UNIVERSITY",
      explanationStyle: "SOCRATIC_HINTS",
      subjects: ["Computer Science", "Calculus"],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Action 2: Gamification update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      xpPoints: 120,
      scholarLevel: 2,
      currentStreak: 2,
      longestStreak: 2,
      lastStudyDate: "2026-12-04",
      totalSolved: 3,
      unlockedBadges: ["first_spark"],
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Action 3: Reminder update succeeds
  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      reminderEnabled: true,
      reminderHour: 20,
      reminderMinute: 30,
      updatedAt: new Date(Date.now() - 200),
    })
  );

  // Reject immutable createdAt or userId change
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 100),
      updatedAt: new Date(Date.now() - 100),
    })
  );
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      userId: BOB_UID,
      updatedAt: new Date(Date.now() - 100),
    })
  );

  // Cross-user read & write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).update({
      xpPoints: 9999,
      updatedAt: new Date(Date.now() - 100),
    })
  );
});

test("Questions subcollection: create, bookmark toggle, query, and security bounds", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);
  const col = aliceDb.collection("users").doc(ALICE_UID).collection("questions");

  // Create without @DocumentId "id" succeeds
  await assertSucceeds(col.doc("q_1").set(validQuestionPayload(ALICE_UID, now)));

  // Reject extra "id" field
  await assertFails(
    col.doc("q_2").set({
      id: "q_2",
      ...validQuestionPayload(ALICE_UID, now),
    })
  );

  // Bookmark partial update succeeds
  await assertSucceeds(
    col.doc("q_1").update({
      bookmarked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject mutating answerMarkdown or xpAwarded on update
  await assertFails(
    col.doc("q_1").update({
      xpAwarded: 500,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Owner list query succeeds
  await assertSucceeds(col.orderBy("createdAt", "desc").get());

  // Cross-user list/get/delete denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("questions").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("questions").doc("q_1").delete()
  );
});

test("ChatMessages & QuizAttempts subcollections: valid payloads and immutability", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const now = new Date(Date.now() - 5000);

  const chatCol = aliceDb.collection("users").doc(ALICE_UID).collection("chatMessages");
  await assertSucceeds(chatCol.doc("m_1").set(validChatMessagePayload(ALICE_UID, now)));
  await assertSucceeds(
    chatCol.doc("m_1").update({
      bookmarked: true,
      updatedAt: new Date(Date.now() - 1000),
    })
  );
  await assertSucceeds(chatCol.orderBy("createdAt", "asc").get());

  const quizCol = aliceDb.collection("users").doc(ALICE_UID).collection("quizAttempts");
  await assertSucceeds(quizCol.doc("quiz_1").set(validQuizAttemptPayload(ALICE_UID, now)));

  // Quiz attempts cannot have correctCount > totalQuestions
  await assertFails(
    quizCol.doc("quiz_bad").set({
      ...validQuizAttemptPayload(ALICE_UID, now),
      correctCount: 99,
    })
  );

  // Quiz attempts are immutable (update denied)
  await assertFails(
    quizCol.doc("quiz_1").update({
      correctCount: 5,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user access denied
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("quizAttempts").get()
  );
});
