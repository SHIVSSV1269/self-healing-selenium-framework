# Test Plan — FreightDesk Shipment Tracking Dashboard

**Module:** Shipment tracking dashboard (Ops Console)
**Prepared by:** SDET
**Version:** 1.0

---

## 1. Objective

Verify that operations staff can locate, filter and add shipments on the tracking dashboard, and
that the displayed counts remain consistent with the data rendered.

## 2. Scope

**In scope**

- Dashboard load and default listing
- Search by container number, route and carrier
- Status filtering (In Transit / Delivered / Delayed)
- Shipment creation and the resulting metric updates
- Consistency between the result counter and the rendered grid

**Out of scope**

- Authentication and authorisation
- Carrier API integrations and live ETA feeds
- Billing, invoicing and rate procurement
- Mobile viewport layout (tracked separately)

## 3. Test strategy

| Level | Approach | Owner |
|---|---|---|
| Smoke | Dashboard loads, grid populates | Automated, every commit |
| Functional regression | Search, filter, create | Automated, every commit |
| Cross-browser | Chrome + Firefox via Dockerised Grid | Automated, every commit |
| Exploratory | Unscripted session against new builds | Manual, per release |
| Accessibility | Labels, keyboard traversal | Manual, per release |

Automation runs on a pinned, containerised Grid so browser and driver versions are part of the
build rather than a property of any individual machine.

## 4. Entry criteria

- Build deployed and reachable
- No open Blocker defects against the module
- Test data (six seeded shipments across three statuses) present

## 5. Exit criteria

- 100% of Critical and Blocker cases pass
- No open Blocker or Critical defects
- Automated regression pack green on Chrome and Firefox
- Every heal recorded in the run has been reviewed and either accepted or raised as a defect

## 6. Test environment

| Item | Value |
|---|---|
| Application | FreightDesk Ops Console (static build, served locally) |
| Browsers | Chrome (latest), Firefox (latest) — containerised, pinned |
| Grid | Selenium Grid 4.25.0, hub + 2 nodes, 3 sessions each |
| Java / Build | JDK 21, Maven 3.9 |
| Reporting | Allure 2.29, plus `heal-report.json` audit trail |

---

## 7. Requirements Traceability Matrix

| Req ID | Requirement | Test case(s) | Automated | Severity |
|---|---|---|---|---|
| FR-01 | Dashboard lists all shipments on load | TC-01 | `showsAllShipmentsOnLoad` | Blocker |
| FR-02 | Total Shipments metric reflects the dataset | TC-02 | `showsAllShipmentsOnLoad` | Critical |
| FR-03 | Status filter narrows the grid | TC-03, TC-04 | `filtersByDeliveredStatus` | Critical |
| FR-04 | Search matches container number | TC-05 | `findsShipmentByContainerNumber` | Critical |
| FR-05 | Search matches carrier name | TC-06 | `findsShipmentsByCarrier` | Normal |
| FR-06 | Search matches route | TC-07 | — (manual) | Normal |
| FR-07 | Result counter agrees with rendered rows | TC-08 | `resultCounterMatchesRenderedRows` | Normal |
| FR-08 | Adding a shipment updates grid and metric | TC-09 | `addingShipmentIncrementsTotals` | Critical |
| FR-09 | Empty search restores the full list | TC-10 | — (manual) | Normal |
| NFR-01 | Search controls are keyboard accessible | TC-11 | — (manual) | Normal |

**Coverage:** 8 of 11 cases automated (73%). The three manual cases are exploratory or
accessibility-oriented, where scripted assertions add little over a human pass.

---

## 8. Manual test cases

### TC-01 — Dashboard lists all shipments on load
**Priority:** High · **Severity if failed:** Blocker
| # | Step | Expected |
|---|---|---|
| 1 | Open the dashboard | Page renders without console errors |
| 2 | Observe the grid | Six shipment rows displayed |
| 3 | Observe the footer | Reads "Showing 6 of 6 shipments" |

### TC-03 — Filter by Delivered
**Priority:** High · **Severity if failed:** Critical
| # | Step | Expected |
|---|---|---|
| 1 | Select "Delivered" in the status filter | Grid updates without a page reload |
| 2 | Count the rows | Exactly 2 rows |
| 3 | Inspect the Status column | Every visible badge reads "Delivered" |
| 4 | Check the footer | Reads "Showing 2 of 6 shipments" |

### TC-05 — Search by container number
**Priority:** High · **Severity if failed:** Critical
| # | Step | Expected |
|---|---|---|
| 1 | Enter `MSKU7391045` in the search field | Text accepted |
| 2 | Click **Track** | Grid filters |
| 3 | Verify | Exactly one row, container `MSKU7391045` |

### TC-07 — Search by route *(manual)*
**Priority:** Medium · **Severity if failed:** Normal
| # | Step | Expected |
|---|---|---|
| 1 | Search `Rotterdam` | One row — Nhava Sheva → Rotterdam |
| 2 | Search `Chennai` | One row — Chennai → Singapore |
| 3 | Search `singapore` (lowercase) | Same result — search is case-insensitive |

### TC-09 — Add a shipment
**Priority:** High · **Severity if failed:** Critical
| # | Step | Expected |
|---|---|---|
| 1 | Note the Total Shipments value | Baseline recorded (6) |
| 2 | Click **Add Shipment** | New row appears in the grid |
| 3 | Re-read Total Shipments | Incremented to 7 |
| 4 | Re-read the footer | Reads "Showing 7 of 7 shipments" |

### TC-11 — Keyboard accessibility *(manual)*
**Priority:** Medium · **Severity if failed:** Normal
| # | Step | Expected |
|---|---|---|
| 1 | Tab from the top of the page | Focus reaches search, filter, Track, Add Shipment in visual order |
| 2 | Focus the search field, type a query, press Enter | Grid filters without clicking Track |
| 3 | Inspect controls with a screen reader | Search and filter expose meaningful accessible names |

---

## 9. Defect report — raised from the v3 build

> Included as a worked example of the report format this project uses, and because the
> automated suite is what caught it.

| Field | Value |
|---|---|
| **ID** | FD-1042 |
| **Title** | "Add Shipment" button missing from dashboard toolbar — operators cannot create shipments |
| **Environment** | Ops Console v3.0, Chrome 151 (containerised), Grid 4.25.0 |
| **Build** | `v3-regression` |
| **Severity** | **Critical** — a primary user workflow is completely unavailable, with no workaround |
| **Priority** | **High** — shipment creation is a daily operational task; ops are blocked from onboarding new consignments |
| **Steps to reproduce** | 1. Open the Ops Console dashboard.<br>2. Inspect the toolbar to the right of the **Track** button. |
| **Expected** | An **Add Shipment** button is present and creates a new shipment when clicked. |
| **Actual** | The button is absent from the DOM. No alternative entry point to create a shipment exists on the page. |
| **Reproducibility** | 100% (6/6 attempts) |
| **Detected by** | `ShipmentTrackingTest.addingShipmentIncrementsTotals` |
| **Evidence** | Allure attachment; `target/heal-report.json` shows no heal was applied — best structural candidate scored 0.26 against a 0.78 threshold |
| **Notes** | Confirms the healing engine correctly refused to rebind the missing button to the adjacent **Track** button. A framework that healed here would have reported this build green. |

**On severity vs priority:** severity measures impact on the product, priority measures urgency of
the fix. They are set by different people for different reasons and they do not always agree — a
misspelled word in the company name on the landing page is low severity and high priority; a crash
in an internal tool used once a quarter is high severity and low priority. This defect is high on
both, which is why it blocks the release.

---

## 10. Risks and mitigations

| Risk | Impact | Mitigation |
|---|---|---|
| Locator churn from frontend refactors | Suite goes red for non-bugs; trust erodes | Self-healing engine with a full audit trail |
| Healing masks a genuine regression | A caught bug ships | Confidence floor, uniqueness check, per-test heal budget, CI step asserting the v3 build fails |
| Browser/driver version drift | "Works on my machine" failures | Pinned containerised Grid |
| Suite runtime grows past the commit-feedback window | Team stops running it per commit | Parallel execution across Grid nodes |
| Fingerprint baseline drifts from reality | Healing degrades quietly | Baseline is committed and reviewed in PRs; heal count trended in CI |

## 11. Deliverables

- Automated regression pack (TestNG + Selenium)
- Allure HTML report, published from CI
- `heal-report.json` audit trail per run
- This test plan, traceability matrix and manual case pack
- Defect reports
