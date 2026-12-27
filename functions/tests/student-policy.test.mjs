import assert from "node:assert/strict";
import test from "node:test";
import {
  domainSuffixes,
  hashOtp,
  isEligibleStudentAge,
  maskEmail,
  parseStudentEmail,
  swotCandidatePaths,
  verifyOtpHash,
} from "../lib/student-policy.js";

test("parseStudentEmail accepts valid academic emails and rejects malformed input", () => {
  assert.deepEqual(parseStudentEmail("  John.Doe@CS.IITB.AC.IN "), {
    normalizedEmail: "john.doe@cs.iitb.ac.in",
    domain: "cs.iitb.ac.in",
  });
  assert.equal(parseStudentEmail("not-an-email"), null);
  assert.equal(parseStudentEmail("a@localhost"), null);
  assert.equal(parseStudentEmail("a@@b.edu"), null);
});

test("swotCandidatePaths and domainSuffixes resolve hierarchical domain paths", () => {
  assert.deepEqual(swotCandidatePaths("cs.iitb.ac.in"), [
    "in/ac/iitb/cs.txt",
    "in/ac/iitb.txt",
    "in/ac.txt",
  ]);
  assert.deepEqual(swotCandidatePaths("stanford.edu"), [
    "edu/stanford.txt",
    "edu.txt",
  ]);
  assert.deepEqual(domainSuffixes("cs.iitb.ac.in"), [
    "cs.iitb.ac.in",
    "iitb.ac.in",
    "ac.in",
  ]);
});

test("isEligibleStudentAge enforces under-25 policy", () => {
  assert.equal(isEligibleStudentAge(19), true);
  assert.equal(isEligibleStudentAge(24), true);
  assert.equal(isEligibleStudentAge(25), false);
  assert.equal(isEligibleStudentAge(30), false);
  assert.equal(isEligibleStudentAge(null, true), false);
});

test("OTP hash verification succeeds only for matching 6-digit code and uid/salt", () => {
  const hash = hashOtp("uid-1", "salt-abc", "482913");
  assert.equal(verifyOtpHash("uid-1", "salt-abc", "482913", hash), true);
  assert.equal(verifyOtpHash("uid-1", "salt-abc", "482914", hash), false);
  assert.equal(verifyOtpHash("uid-2", "salt-abc", "482913", hash), false);
  assert.equal(verifyOtpHash("uid-1", "salt-abc", "abcdef", hash), false);
});

test("maskEmail hides local-part characters cleanly", () => {
  assert.equal(maskEmail("rahul@iitb.ac.in"), "ra***@iitb.ac.in");
});
