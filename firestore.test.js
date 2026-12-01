const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_uid_123";
const BOB_UID = "bob_uid_456";

const [emulatorHost, emulatorPortStr] = (process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085").split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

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

test("Unauthenticated user cannot read or write any user collections", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);

  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("profile").get());
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).collection("applications").get());
  await assertFails(
    unauthDb.collection("users").doc(ALICE_UID).collection("targetCompanies").doc("stripe").set({
      userId: ALICE_UID,
      companyName: "Stripe",
      boardSlug: "stripe",
      provider: "GREENHOUSE",
      enabled: true,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can create and update MasterProfile; cross-user and ghost fields fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  const profileRef = aliceDb.collection("users").doc(ALICE_UID).collection("profile").doc("master");
  await assertSucceeds(
    profileRef.set({
      userId: ALICE_UID,
      fullName: "Alex Mercer",
      email: "alex@example.com",
      phone: "+1 555 0100",
      location: "San Francisco, CA",
      linkedinUrl: "https://linkedin.com/in/alex",
      githubUrl: "https://github.com/alex",
      portfolioUrl: "",
      baseSummary: "Senior Android & Backend Engineer",
      targetRoles: ["Senior Software Engineer"],
      experiences: [{ id: "exp1", company: "FinStream", role: "Senior SWE", location: "Remote", startDate: "2023", endDate: "Present", bullets: ["Built Kotlin & Kafka pipelines."] }],
      projects: [],
      skillGroups: [{ category: "Languages", items: ["Kotlin", "Python"] }],
      education: [{ id: "edu1", institution: "State Univ", degree: "BSc CS", dates: "2019", details: "" }],
      faqs: [{ id: "faq1", question: "Work Authorization", answer: "US Citizen" }],
      createdAt: past,
      updatedAt: past,
    })
  );

  // Partial update allowed
  await assertSucceeds(
    profileRef.update({
      baseSummary: "Staff Software Engineer",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject createdAt mutation
  await assertFails(
    profileRef.update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    profileRef.update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Cross-user read/write denied
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("master").get());
  await assertFails(
    bobDb.collection("users").doc(ALICE_UID).collection("profile").doc("master").update({
      fullName: "Hijacked",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can CRUD TargetCompanies with valid providers only", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const compRef = aliceDb.collection("users").doc(ALICE_UID).collection("targetCompanies").doc("gh_stripe");

  await assertSucceeds(
    compRef.set({
      userId: ALICE_UID,
      companyName: "Stripe",
      boardSlug: "stripe",
      provider: "GREENHOUSE",
      enabled: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    compRef.update({
      enabled: false,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject invalid provider enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("targetCompanies").doc("bad").set({
      userId: ALICE_UID,
      companyName: "BadCo",
      boardSlug: "bad",
      provider: "WORKDAY",
      enabled: true,
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can create, update status, edit tailoring, and list JobApplications; @DocumentId id forbidden in body", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const appRef = aliceDb.collection("users").doc(ALICE_UID).collection("applications").doc("app_1");

  await assertSucceeds(
    appRef.set({
      userId: ALICE_UID,
      companyName: "Stripe",
      roleTitle: "Backend Engineer",
      jobUrl: "https://boards.greenhouse.io/stripe/jobs/123",
      sourceBoard: "GREENHOUSE",
      jdText: "Looking for Kotlin and distributed systems experience.",
      status: "TAILORED",
      fitScore: 88,
      matchedKeywords: ["Kotlin", "Distributed Systems"],
      missingRequirements: [],
      tailoredSummary: "Backend engineer with distributed systems expertise.",
      tailoredSkillGroups: [{ category: "Languages", items: ["Kotlin"] }],
      tailoredExperience: [],
      tailoredProjects: [],
      coverLetter: "Dear Hiring Manager...",
      verificationPassed: true,
      verificationViolations: [],
      notes: "",
      createdAt: past,
      updatedAt: past,
    })
  );

  // List subcollection succeeds for owner, fails for other user
  await assertSucceeds(aliceDb.collection("users").doc(ALICE_UID).collection("applications").get());
  await assertFails(bobDb.collection("users").doc(ALICE_UID).collection("applications").get());

  // Status + appliedAt update succeeds
  await assertSucceeds(
    appRef.update({
      status: "APPLIED",
      notes: "Submitted via HITL copilot",
      appliedAt: new Date(Date.now() - 1000),
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Inline tailoring edit succeeds
  await assertSucceeds(
    appRef.update({
      tailoredSummary: "Updated tailored summary.",
      coverLetter: "Updated cover letter.",
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject @DocumentId "id" key in body
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("applications").doc("app_bad").set({
      id: "app_bad",
      userId: ALICE_UID,
      companyName: "Acme",
      roleTitle: "SWE",
      status: "TAILORED",
      fitScore: 70,
      verificationPassed: true,
      createdAt: past,
      updatedAt: past,
    })
  );

  // Reject future timestamp
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).collection("applications").doc("app_future").set({
      userId: ALICE_UID,
      companyName: "Acme",
      roleTitle: "SWE",
      status: "TAILORED",
      fitScore: 70,
      verificationPassed: true,
      createdAt: new Date(Date.now() + 60000),
      updatedAt: past,
    })
  );
});
