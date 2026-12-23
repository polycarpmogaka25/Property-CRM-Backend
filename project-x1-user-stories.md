# project-x1 | Rental Management User Stories

| Document type   | Platform                | Stories | Roles |
|-----------------|-------------------------|--------:|-------|
| Product backlog | Android and Spring Boot |      43 | 4     |

A tenancy starts with a visit and ends with two separate outcomes:

- **Management** gets possession of the unit back.
- **The tenant** gets a statement that accounts for every shilling.

The app should show the outstanding outcome, the owner of the next action, and the due time.

## Document navigation

| Section                                                                         | Purpose                                                          |
|---------------------------------------------------------------------------------|------------------------------------------------------------------|
| [Scope and implementation decisions](#1-scope-and-implementation-decisions)     | Existing behaviour, proposed extensions, and rollout guidance    |
| [Who can decide](#2-who-can-decide)                                             | Action owners and evidence required for completion               |
| [Lifecycle and closure rules](#3-lifecycle-and-closure-rules)                   | Record states, deadlines, and unit availability                  |
| [Tenant stories](#4-tenant-stories)                                             | 13 stories from registration through deposit settlement          |
| [Agent stories](#5-agent-stories)                                               | 8 listing, viewing, application, arrears, and commission stories |
| [Caretaker stories](#6-caretaker-stories)                                       | 8 viewing, handover, repair, meter, and inspection stories       |
| [Admin stories](#7-admin-stories)                                               | 14 staff, approval, payment, dispute, refund, and audit stories  |
| [Payment and approval notes](#8-payment-and-approval-implementation-notes)      | M-Pesa, monetary rules, and a worked KES example                 |
| [Android screens and acceptance tests](#9-android-screens-and-acceptance-tests) | Screen queues, cross-role tests, and definition of done          |

### Quick story index

| Role      | Stories                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                                |
|-----------|--------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Tenant    | [T01](#t01--register-and-sign-in) Register · [T02](#t02--compare-available-units) Compare · [T03](#t03--book-a-viewing) Viewing · [T04](#t04--apply-for-a-unit) Apply · [T05](#t05--review-an-offer-and-sign) Offer · [T06](#t06--pay-rent-or-a-deposit) Pay · [T07](#t07--query-a-statement) Statement · [T08](#t08--accept-the-move-in-record) Move-in · [T09](#t09--report-a-fault) Fault · [T10](#t10--request-a-payment-plan) Payment plan · [T11](#t11--renew-the-lease) Renew · [T12](#t12--give-notice-and-move-out) Notice · [T13](#t13--review-my-deposit-settlement) Settlement                                                                                                                                                                                                             |
| Agent     | [AG01](#ag01--submit-a-property-listing) Listing · [AG02](#ag02--handle-a-prospect-enquiry) Enquiry · [AG03](#ag03--coordinate-a-viewing) Viewing · [AG04](#ag04--screen-an-application) Screen · [AG05](#ag05--prepare-a-lease-offer) Offer · [AG06](#ag06--follow-up-arrears) Arrears · [AG07](#ag07--coordinate-departure-and-relisting) Relisting · [AG08](#ag08--claim-a-commission) Commission                                                                                                                                                                                                                                                                                                                                                                                                   |
| Caretaker | [C01](#c01--host-a-fallback-viewing) Viewing · [C02](#c02--hand-over-keys) Handover · [C03](#c03--triage-repairs) Triage · [C04](#c04--request-repair-spending) Spending · [C05](#c05--execute-a-work-order) Work order · [C06](#c06--capture-utility-readings) Readings · [C07](#c07--inspect-a-departing-unit) Inspection · [C08](#c08--clear-a-vacant-unit) Clearance                                                                                                                                                                                                                                                                                                                                                                                                                               |
| Admin     | [AD01](#ad01--provision-and-revoke-staff-access) Staff · [AD02](#ad02--approve-inventory-and-pricing) Inventory · [AD03](#ad03--decide-an-application-and-reservation) Application · [AD04](#ad04--issue-rent-and-utility-bills) Billing · [AD05](#ad05--verify-a-direct-payment) Direct payment · [AD06](#ad06--reconcile-m-pesa-exceptions) M-Pesa · [AD07](#ad07--review-a-concession-or-payment-plan) Concession · [AD08](#ad08--authorize-repair-costs) Repair costs · [AD09](#ad09--verify-service-completion) Verification · [AD10](#ad10--complete-a-vacation-notice) Departure · [AD11](#ad11--decide-a-dispute) Disputes · [AD12](#ad12--approve-deposit-deductions-and-refunds) Deductions · [AD13](#ad13--execute-payouts-and-reversals) Payouts · [AD14](#ad14--audit-overdue-work) Audit |

### How to read each story

1. **The role statement** describes the user's goal.
2. **Acceptance criteria** are the requirements that must be implemented.
3. **Terminal outcomes** are the allowed final results.
4. Use the linked records and owner fields to distinguish separate decisions, financial actions, and physical actions.

## 1. Scope and implementation decisions

This is a proposed specification based on the [shared project discussion](https://share.gemini.google/l1irE8pmCyx6). The
discussion includes several implementation drafts. Routes and states below are design references, unverified against a
running server. The four requested roles own the stories. The existing landlord remains an external approver and
fallback where property permissions require one.

| Workflow    | Project behaviour to preserve                                                                                                                                                               | Proposed extension or decision                                                                                                                                                          |
|-------------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|-----------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| Identity    | JWT, Google or password login, profile via GET /api/users/me                                                                                                                                | Staff by invitation. Include residence only when assigned. Show reservation separately from move-in date.                                                                               |
| Viewing     | POST and GET /api/viewings, PATCH /api/viewings/{id}/status. Assigned agent first, caretaker fallback. Tenant may cancel only.                                                              | Use PENDING from the later draft. Normalize earlier REQUESTED at the API boundary. Add decline, expiry and no-show outcomes. Collect availability separately from staff status updates. |
| Reservation | POST /api/units/{id}/reserve links the tenant to a unit                                                                                                                                     | Add an application decision and timed hold. If direct reservation remains enabled, enforce the same exclusivity check.                                                                  |
| Payment     | POST /api/payments, GET /api/payments and /api/payments/{paymentId}. The draft completes direct references immediately and a successful initial callback can mark a reserved unit OCCUPIED. | Verify direct payments before posting. Require all mandatory move-in charges and signatures before occupancy. Monthly rent never changes unit assignment.                               |
| Maintenance | POST and GET /api/maintenance, PATCH /api/maintenance/{id}. Route to caretaker, then agent, then landlord. Staff control status.                                                            | Add approval, work orders and verification. Tenant feedback is a separate action.                                                                                                       |
| Departure   | POST and GET /api/vacation-notices, PATCH /api/vacation-notices/{id}. Withdrawal by tenant, completion by authorized management.                                                            | Separate physical release, readiness and financial settlement. Block advertising while repairs remain.                                                                                  |

**Suggested rollout.** First deliver identity, staff scope, inventory, viewings, reservations, payments, reconciliation,
maintenance, notices and refunds. Add formal application screening, electronic offers, instalments, commissions and
meter-based billing as extensions. If signatures are collected outside the app, record a verified lease reference before
enabling the proposed occupancy check.

## 2. Who can decide

| Action                         | Initiator                               | Decision owner                                   | Evidence required for completion                                       |
|--------------------------------|-----------------------------------------|--------------------------------------------------|------------------------------------------------------------------------|
| Viewing                        | Tenant                                  | Assigned host or authorized management           | Attendance, cancellation or reason for failure                         |
| Listing and rental terms       | Agent                                   | Delegated admin or landlord                      | Approved version and readiness                                         |
| Reservation                    | Tenant or agent on a documented request | Authorized property reviewer                     | Exclusive hold, tenant and expiry                                      |
| M-Pesa collection              | Tenant                                  | Backend verifies provider result                 | Unique receipt matched to attempt                                      |
| Direct reference or correction | Tenant or staff member                  | Independent authorized admin                     | Matched transaction or adjustment entry                                |
| Repair expense                 | Caretaker                               | Delegated admin within limit, otherwise landlord | Approved quote, payer consent where applicable and completion evidence |
| Key handover                   | Caretaker                               | Server checks clearance, parties acknowledge     | Inventory and handover record                                          |
| Refund or commission           | Assigned staff                          | Independent authorized approver                  | Separate provider-confirmed payout                                     |
| Departure                      | Tenant                                  | Assigned management with completion permission   | Possession and inspection record                                       |
| Appeal                         | Affected party                          | Reviewer independent of original decision        | Reasoned decision and linked remedy                                    |

An admin role alone does not establish financial authority. Check property scope, effective delegation, amount limit,
identity and conflicts on every server action. Where no independent approver exists, route to an eligible landlord or
delegated reviewer. Block execution while authority is missing.

## 3. Lifecycle and closure rules

Each story ends the interaction named in its title. Several roles can act on one record. For example, T03, AG03 and C01
share one viewing ID. A completed inspection, an approved deduction and a paid refund are three distinct records.

| Record               | Active states in usual order                          | Terminal outcomes and consequence                                                                                    |
|----------------------|-------------------------------------------------------|----------------------------------------------------------------------------------------------------------------------|
| Viewing              | PENDING → CONFIRMED, or RESCHEDULED → CONFIRMED       | COMPLETED, CANCELLED, DECLINED, EXPIRED, HOST_NO_SHOW or TENANT_NO_SHOW releases slot                                |
| Approval             | SUBMITTED → UNDER_REVIEW ↔ CHANGES_REQUESTED          | APPROVED, REJECTED, WITHDRAWN, EXPIRED or SUPERSEDED freezes that version                                            |
| Hold                 | ACTIVE → AWAITING_PAYMENT or PAYMENT_CHECK            | CONVERTED, RELEASED, CANCELLED or EXPIRED ends exclusivity for this hold                                             |
| Lease                | AWAITING_START → ACTIVE → NOTICE_GIVEN                | ENDED, TERMINATED or CANCELLED preserves history. Withdrawal of notice returns an active lease to ACTIVE.            |
| Payment attempt      | INITIATED → PENDING → VERIFYING                       | COMPLETED, FAILED, CANCELLED, EXPIRED or TRANSFERRED_TO_RECONCILIATION                                               |
| Invoice              | OPEN → PARTIALLY_PAID, with overdue and dispute flags | PAID, VOIDED, CREDITED or WRITTEN_OFF only when the entire amount is accounted for                                   |
| Instalment plan      | ACTIVE → AT_RISK                                      | FULFILLED, DEFAULTED, CANCELLED or REPLACED. Remaining debt survives default.                                        |
| Maintenance          | OPEN → IN_PROGRESS → RESOLVED                         | CLOSED with a resolution reason. Failed verification before closure returns to IN_PROGRESS as a proposed extension.  |
| Notice               | SUBMITTED → ACKNOWLEDGED → INSPECTION_SCHEDULED       | COMPLETED or WITHDRAWN. An objection is a separate case.                                                             |
| Settlement           | CALCULATING → UNDER_REVIEW → PAYOUT_DUE or DISPUTED   | SETTLED, BALANCE_TRANSFERRED or DISPUTE_TRANSFERRED. Transfers require linked cases covering every outstanding item. |
| Refund obligation    | APPROVED → PAYOUT_PENDING → RECONCILING if needed     | PAID or CANCELLED_WITH_AUTHORITY. A failed payout attempt leaves the obligation due.                                 |
| Notification attempt | QUEUED → SENDING                                      | DELIVERED, FAILED, EXPIRED or SUPPRESSED. Delivery does not constitute consent.                                      |

**Unit availability is reusable.** AVAILABLE → RESERVED → OCCUPIED → AVAILABLE describes a resource. End each
reservation and occupancy separately. If maintenance blocks release, use a readiness flag or proposed UNDER_MAINTENANCE
state. An archived unit cannot accept new bookings.

**Deadline policy for testing.** Suggested defaults use Africa/Nairobi local dates and UTC timestamps. Store the
effective deadline on each record. The 30-day notice flag comes from the shared design.

- Give hosts 24 hours or until the visit starts, whichever comes first. Expire unconfirmed visits. Allow 15 minutes
  before recording a no-show with attendance evidence. Conflicting attendance claims go to review.
- Allow 48 hours for an unsigned offer, 24 hours for a hold unless extended through signature, and 48 hours for document
  corrections. Align the offer expiry with the hold by using the earlier deadline. Do not automatically release a signed
  commitment.
- Query an uncertain payment after 2 minutes. After 15 minutes create a reconciliation case. Require same-day review and
  escalate daily until evidence resolves it. A network timeout cannot prove failure.
- Escalate unattended approvals after 24 hours. Expire unused requests at their recorded validity deadline. If money or
  possession is already owed, preserve that obligation and assign a replacement reviewer.
- Route emergencies immediately. Escalate ordinary unacknowledged repairs after 24 hours and unresolved verification
  after 48 hours. Require an independent check before closing.
- For other open tasks assign a named owner, backup and due date at creation. Review overdue work daily. An escalation
  must never erase debt, imply acceptance or manufacture a successful outcome.

## 4. Tenant stories

### T01 · Register and sign in

As a tenant, I want to register and sign in so I can access my records even if I joined through Google.

**Acceptance criteria**

1. Use POST /api/users/register for email or POST /api/users/google with a verified ID token. Reject public ADMIN
   registration and staff privilege claims.
2. POST /api/users/login returns a signed JWT on success. A Google-only account gets 401 with Google sign-in guidance.
   GET /api/users/me returns the authenticated profile.
3. Record each attempt separately. A retry cannot create a second identity.

**Terminal outcomes**  `AUTHENTICATED` · `DENIED` · `CANCELLED` · `EXPIRED`

### T02 · Compare available units

As a tenant, I want to compare available units so I can understand the full cost before travelling.

**Acceptance criteria**

1. Filter by location, availability, budget and move-in date. Show rent, deposit, recurring charges and which utilities
   are estimates.
2. Show the last availability check. Hide occupied units and private resident details.
3. Recheck before booking. If the unit changed, preserve filters and offer alternatives.

**Terminal outcomes**  `RESULTS_RETURNED` · `NO_MATCH` · `FAILED`

### T03 · Book a viewing

As a tenant, I want to book a viewing so I can reserve a time with someone who can open the unit.

**Acceptance criteria**

1. POST /api/viewings requires an AVAILABLE unit, a future slot and an assigned agent or caretaker. Prevent overlapping
   host appointments. Prefer the assigned agent, otherwise use the caretaker. Reject if neither is assigned. Only the
   owner may cancel as tenant.
2. Show time zone, host, meeting point and confirmation deadline. A proposed change requires my explicit acceptance.
3. Release the slot on cancellation or timeout. Record which party missed a confirmed visit after the grace period.

**Terminal outcomes**  `COMPLETED` · `DECLINED` · `CANCELLED` · `EXPIRED` · `TENANT_NO_SHOW` · `HOST_NO_SHOW`

### T04 · Apply for a unit

As a tenant, I want to apply for a unit so I can submit my details once and track the decision.

**Acceptance criteria**

1. Show required documents, consent, terms and a reference. Prevent duplicate live applications for the same applicant
   and unit.
2. Allow requested corrections before the deadline. Preserve the original submission and show the reason for each
   request.
3. Allow withdrawal until decision. Approval creates a separate expiring offer and exclusive hold in one transaction.

**Terminal outcomes**  `APPROVED` · `REJECTED` · `WITHDRAWN` · `EXPIRED` · `UNIT_UNAVAILABLE`

### T05 · Review an offer and sign

As a tenant, I want to review an offer and sign so I can know exactly what I am committing to.

**Acceptance criteria**

1. Show unit, dates, rent, deposit, fees, payment deadline and the version to sign. Allow download before acceptance.
2. Require confirmed identity and signatures from all required parties. A price change supersedes the unsigned version
   and requires fresh consent.
3. Issue move-in charges once fully signed. Decline or expiry releases the associated hold unless another valid
   obligation exists.

**Terminal outcomes**  `SIGNED` · `DECLINED` · `EXPIRED` · `SUPERSEDED`

### T06 · Pay rent or a deposit

As a tenant, I want to pay rent or a deposit so I can avoid paying twice when my phone loses connectivity.

**Acceptance criteria**

1. Select an invoice and allowed amount. Show currency, fees, allocation and remaining balance before confirming M-Pesa
   STK Push or direct reference payment.
2. Persist the attempt reference before leaving the app. Restore it on return. Show PROCESSING during uncertain
   settlement and provide a status check.
3. Only verified funds generate a receipt. A failed attempt leaves the invoice collectible. A second tap returns the
   same attempt.

**Terminal outcomes**  `COMPLETED` · `FAILED` · `CANCELLED` · `EXPIRED` · `TRANSFERRED_TO_RECONCILIATION`

### T07 · Query a statement

As a tenant, I want to query a statement so I can explain an unexpected balance or missing receipt.

**Acceptance criteria**

1. Display opening balance, dated charges, receipts, credits and closing balance. Keep refundable deposits separate from
   rent.
2. Select a line, provide evidence and receive a case ID. Flag only the contested amount and show undisputed dues.
3. Show the reviewer’s explanation and any linked adjustment. An accepted correction closes only after posting.

**Terminal outcomes**  `CORRECTED` · `EXPLAINED` · `WITHDRAWN` · `TRANSFERRED_TO_DISPUTE`

### T08 · Accept the move-in record

As a tenant, I want to accept the move-in record so I can avoid liability for existing damage.

**Acceptance criteria**

1. Review room photos, meter readings, keys and defects with the caretaker. Add timestamped comments before signing.
2. Allow acceptance with agreed defects and generate repair tickets. Escalate disputed facts for independent review.
3. Provide both parties a copy. A blocked handover preserves the reason and creates a follow-up appointment or case.

**Terminal outcomes**  `ACCEPTED` · `ACCEPTED_WITH_DEFECTS` · `BLOCKED` · `CANCELLED`

### T09 · Report a fault

As a tenant, I want to report a fault so I can get a repair without giving unrestricted entry.

**Acceptance criteria**

1. Require my own OCCUPIED unit, category, priority, description and optional photo URLs. Select unit, severity,
   description, attachments and access windows. Display the configured emergency contact for urgent issues.
2. Track triage, appointment, approved scope and progress. Request explicit consent for tenant charges and changed
   access times.
3. Send feedback to staff. Only authorized staff or management may close. Record resolved, duplicate, withdrawn,
   declined or referred as the closure reason. A contested referral needs a linked case.

**Terminal outcomes**  `CLOSED`

### T10 · Request a payment plan

As a tenant, I want to request a payment plan so I can agree manageable instalments before missing rent.

**Acceptance criteria**

1. Select eligible invoices, propose dates and amounts and view the original due dates.
2. Require instalments to total the covered balance. Accept or decline a counteroffer before its deadline.
3. Accepted terms create a tracked plan. A rejected request leaves original obligations unchanged.

**Terminal outcomes**  `AGREED` · `REJECTED` · `WITHDRAWN` · `EXPIRED`

### T11 · Renew the lease

As a tenant, I want to renew the lease so I can secure my next term before the current one ends.

**Acceptance criteria**

1. Compare existing and proposed prices, dates and changed clauses side by side.
2. Accept the current version or decline. Validate that the new term cannot overlap another signed lease.
3. Create one linked future lease after signatures. Expiry leaves the current lease intact and triggers end-of-term
   review.

**Terminal outcomes**  `RENEWED` · `DECLINED` · `EXPIRED` · `SUPERSEDED`

### T12 · Give notice and move out

As a tenant, I want to give notice and move out so I can leave with proof of possession and a clear settlement.

**Acceptance criteria**

1. Require my own OCCUPIED unit, a reason, a date today or later and no active notice. Submit intended date, forwarding
   contact and preferred inspection slot. Receive a dated acknowledgement immediately.
2. Flag fewer than 30 calendar days as shortNotice. Allow only withdrawal by the tenant while active. Show any date
   conflict and route contested terms for review. Record keys returned and final readings independently of arrears.
3. Close the physical departure once possession is documented. Open a separate settlement even if a balance remains.

**Terminal outcomes**  `COMPLETED` · `WITHDRAWN`

### T13 · Review my deposit settlement

As a tenant, I want to review my deposit settlement so I can recover the amount owed and challenge specific deductions.

**Acceptance criteria**

1. See deposit held, itemized deductions, supporting evidence, prior refunds and proposed net amount.
2. Accept or challenge individual items. Track undisputed funds independently and verify masked payout details.
3. Show settlement reference after confirmed payout. Transfer any excess debt to a separate receivable and disputed
   items to named cases.

**Terminal outcomes**  `SETTLED` · `BALANCE_TRANSFERRED` · `DISPUTE_TRANSFERRED`

## 5. Agent stories

### AG01 · Submit a property listing

As an agent, I want to submit a property listing so I can advertise accurate terms for units I represent.

**Acceptance criteria**

1. Verify assignment. Record unit identifier, location, utilities, rent, deposit, photos and earliest availability.
2. Validate required fields and duplicate unit numbers within the property. Submit a version for admin review.
3. Publish only the approved version after readiness checks. Return reasons on rejection and link any resubmission.

**Terminal outcomes**  `PUBLISHED` · `REJECTED` · `WITHDRAWN` · `EXPIRED` · `SUPERSEDED`

### AG02 · Handle a prospect enquiry

As an agent, I want to handle a prospect enquiry so I can turn an interested prospect into a scheduled visit.

**Acceptance criteria**

1. Claim an assigned enquiry with contact preference and desired unit. Show prior contact to prevent duplicate outreach.
2. Answer questions or offer eligible slots. Record consent before sharing contact details with a host.
3. Link the booking on conversion. Stop reminders on opt-out or after the contact deadline.

**Terminal outcomes**  `CONVERTED` · `ANSWERED` · `OPTED_OUT` · `EXPIRED` · `DUPLICATE`

### AG03 · Coordinate a viewing

As an agent, I want to coordinate a viewing so I can prevent wasted trips and double bookings.

**Acceptance criteria**

1. Check unit availability and host assignment again before confirmation. Reserve the selected slot atomically.
2. Offer alternatives if the host becomes unavailable. Retain the original confirmed slot until replacement is accepted
   where feasible.
3. Record attendance or a specific no-show with time and reason. Notify the tenant and release unused capacity.

**Terminal outcomes**  `COMPLETED` · `DECLINED` · `CANCELLED` · `EXPIRED` · `TENANT_NO_SHOW` · `HOST_NO_SHOW`

### AG04 · Screen an application

As an agent, I want to screen an application so I can give the reviewer a complete and consistent file.

**Acceptance criteria**

1. Check required evidence against the published checklist. Record missing items separately from recommendations.
2. Request specific corrections with a due date. Restrict document access to the assigned team.
3. Deliver a versioned recommendation to the admin queue. A recommendation cannot reserve the unit or take payment.

**Terminal outcomes**  `RECOMMENDED` · `NOT_RECOMMENDED` · `WITHDRAWN` · `EXPIRED`

### AG05 · Prepare a lease offer

As an agent, I want to prepare a lease offer so I can convert an approved application into signed terms.

**Acceptance criteria**

1. Use the approved hold, pricing and applicant. Block changes outside the approval or expired hold.
2. Send a versioned offer and monitor required signatures. Route negotiated changes through new approval.
3. After signing, track funding separately. Release expired unsigned offers and notify the next eligible applicant for
   review.

**Terminal outcomes**  `SIGNED` · `DECLINED` · `EXPIRED` · `SUPERSEDED`

### AG06 · Follow up arrears

As an agent, I want to follow up arrears so I can help a tenant resolve an overdue balance accurately.

**Acceptance criteria**

1. Check posted payments, open disputes and active plans before contact. Show only assigned accounts.
2. Send an itemized reminder through the preferred channel. Log promises and route concessions for independent approval.
3. Stop this follow-up when paid or a plan is active. Transfer unresolved balances with contact history to the admin
   queue.

**Terminal outcomes**  `PAID` · `PLAN_ACTIVATED` · `DISPUTE_TRANSFERRED` · `COLLECTIONS_TRANSFERRED`

### AG07 · Coordinate departure and relisting

As an agent, I want to coordinate departure and relisting so I can avoid promising a unit before it is ready.

**Acceptance criteria**

1. Arrange inspection with tenant and caretaker. Track possession, keys, defects and repair dependencies.
2. Keep the unit off the available list while occupied or blocked. Provide estimates only for uncertain readiness dates.
3. Publish after caretaker clearance and listing approval. If repairs remain, link a readiness case with a responsible
   owner.

**Terminal outcomes**  `RELISTED` · `WITHDRAWN` · `TRANSFERRED_TO_REPAIRS`

### AG08 · Claim a commission

As an agent, I want to claim a commission so I can receive the agreed fee for a completed letting.

**Acceptance criteria**

1. Reference the lease, qualifying milestone and approved rate. Show calculation and evidence. Reject duplicate claims
   for the same milestone.
2. Submit to an independent reviewer. Keep claim decision separate from payout and disclose any adjustments.
3. Show payment reference or failure case. A reversed qualifying payment triggers separate review of any paid
   commission.

**Terminal outcomes**  `PAID` · `REJECTED` · `WITHDRAWN` · `TRANSFERRED_TO_RECONCILIATION`

## 6. Caretaker stories

### C01 · Host a fallback viewing

As a caretaker, I want to host a fallback viewing so I can show a unit when the property has no assigned agent.

**Acceptance criteria**

1. Accept only appointments assigned to me. See the prospect’s contact and meeting details without their financial
   records.
2. Confirm the time or propose a future replacement through the viewing status action. Check availability before
   admitting the visitor.
3. Record attendance, cancellation or no-show and pass interest back to the property team. Attendance confers no
   reservation.

**Terminal outcomes**  `COMPLETED` · `CANCELLED` · `DECLINED` · `EXPIRED` · `HOST_NO_SHOW` · `TENANT_NO_SHOW`

### C02 · Hand over keys

As a caretaker, I want to hand over keys so I can give the correct resident access to a cleared unit.

**Acceptance criteria**

1. Check the server’s handover permission, identity, unit and approved move-in date. A screenshot of a payment is
   insufficient.
2. Record key count, readings, inventory and defects. Capture both acknowledgements and actual handover time.
3. Block mismatched identities or missing clearance. Assign a resolution task to management and issue no keys.

**Terminal outcomes**  `ACCEPTED` · `ACCEPTED_WITH_DEFECTS` · `BLOCKED` · `CANCELLED`

### C03 · Triage repairs

As a caretaker, I want to triage repairs so I can prioritize faults and preserve a clear record.

**Acceptance criteria**

1. Receive assigned OPEN requests with location, priority, description and optional photos. Link duplicate reports to
   the original.
2. Acknowledge, assess urgency, document access permission and set an appointment. Escalate emergencies immediately to
   the configured responder.
3. End triage with a work order, linked duplicate or documented referral. Keep the underlying repair visible until
   closure.

**Terminal outcomes**  `WORK_ORDER_CREATED` · `DUPLICATE` · `REFERRED`

### C04 · Request repair spending

As a caretaker, I want to request repair spending so I can secure approval before committing funds.

**Acceptance criteria**

1. Attach diagnosis, quote, supplier, labour, parts, payer, currency and validity date. Show prior estimates.
2. Wait for approval before paid work. Resubmit increased cost or changed supplier as a new version. Record urgent
   protective action under property policy.
3. A declined quote leaves the fault open for an alternative. Expired approval cannot authorize a new purchase.

**Terminal outcomes**  `APPROVED` · `REJECTED` · `WITHDRAWN` · `EXPIRED` · `SUPERSEDED`

### C05 · Execute a work order

As a caretaker, I want to execute a work order so I can prove what was repaired and what it cost.

**Acceptance criteria**

1. Validate scope, approval and access window. Record start, work performed, materials and actual cost.
2. Upload completion evidence, invoice and test results. Mark the repair RESOLVED for verification. Failed verification
   creates another work order against the open ticket.
3. If access fails, record the attempt and arrange another visit. Close the work order separately from the maintenance
   ticket.

**Terminal outcomes**  `WORK_COMPLETED` · `ACCESS_FAILED` · `CANCELLED` · `REFERRED`

### C06 · Capture utility readings

As a caretaker, I want to capture utility readings so I can make each consumption charge traceable.

**Acceptance criteria**

1. Select meter, unit, period and timestamp. Capture a photo and show the previous accepted reading.
2. Flag decreasing values, replacements, duplicate periods and large variances for review. Never silently replace an
   accepted reading.
3. Only accepted readings feed billing. Route corrections through a linked adjustment if already billed.

**Terminal outcomes**  `ACCEPTED` · `REJECTED` · `DUPLICATE` · `SUPERSEDED`

### C07 · Inspect a departing unit

As a caretaker, I want to inspect a departing unit so I can distinguish existing defects from new damage.

**Acceptance criteria**

1. Compare each room with the move-in record. Capture readings, keys, evidence, tenant comments and attendance.
2. Separate wear, pre-existing defects and proposed chargeable damage. Record disagreement without treating absence as
   acceptance.
3. Send the signed or witnessed report to the reviewer. Never deduct funds directly. Reschedule a missed inspection as a
   new appointment.

**Terminal outcomes**  `SUBMITTED` · `SUBMITTED_WITH_OBJECTIONS` · `NO_ACCESS` · `CANCELLED`

### C08 · Clear a vacant unit

As a caretaker, I want to clear a vacant unit so I can prevent an unready unit from being advertised.

**Acceptance criteria**

1. Check possession, keys, cleaning, fixtures and unresolved defects after departure.
2. Record evidence and mark readiness independently of the outgoing tenant’s balance. Link any blocking item to a work
   order.
3. Notify the agent when ready. A failed inspection requires fresh clearance after repairs.

**Terminal outcomes**  `READY` · `REPAIRS_REQUIRED` · `INSPECTION_CANCELLED`

## 7. Admin stories

### AD01 · Provision and revoke staff access

As an admin, I want to provision and revoke staff access so I can keep property actions within delegated authority.

**Acceptance criteria**

1. Invite staff with a role, property scope and expiry. Validate identity and permission before assignment.
2. Reject self-elevation and out-of-scope assignments. On revocation remove access and transfer outstanding visits,
   approvals and repairs.
3. Record who authorized each grant or removal. An expired invitation requires a new invitation.

**Terminal outcomes**  `GRANTED` · `REVOKED` · `REJECTED` · `EXPIRED` · `CANCELLED`

### AD02 · Approve inventory and pricing

As an admin, I want to approve inventory and pricing so I can prevent inaccurate listings and unauthorized rent changes.

**Acceptance criteria**

1. Compare submitted terms with the previous approved version, property authority and readiness report.
2. Approve, reject with reasons or request changes. Recheck the version before publishing. Preserve signed lease terms.
3. Notify the agent. A new price applies only to eligible future offers and cannot change an issued invoice silently.

**Terminal outcomes**  `APPROVED` · `REJECTED` · `WITHDRAWN` · `EXPIRED` · `SUPERSEDED`

### AD03 · Decide an application and reservation

As an admin, I want to decide an application and reservation so I can prevent competing commitments for one unit.

**Acceptance criteria**

1. Review the submitted version and documented criteria. Check authority and any required landlord decision.
2. Lock the unit, validate AVAILABLE, save the tenant and hold deadline, then create the offer once. Resolve competing
   submissions without charging the losing applicant.
3. Record a reason for rejection. If money is pending at expiry, start reconciliation before releasing the hold.

**Terminal outcomes**  `APPROVED` · `REJECTED` · `WITHDRAWN` · `EXPIRED` · `UNIT_UNAVAILABLE`

### AD04 · Issue rent and utility bills

As an admin, I want to issue rent and utility bills so I can charge each household once per billing period.

**Acceptance criteria**

1. Use the active lease, billing dates, approved readings and effective tariff. Preview prorated items and rounding.
2. Generate one invoice per lease, charge type and period or consolidate unique lines. Deliver itemization, due date and
   reference.
3. Retrying the same batch returns existing invoices. Failures name affected units and produce a retry list.

**Terminal outcomes**  `ISSUED` · `DUPLICATE` · `SKIPPED` · `FAILED`

### AD05 · Verify a direct payment

As an admin, I want to verify a direct payment so I can avoid crediting a copied bank reference.

**Acceptance criteria**

1. Compare submitted reference, amount, currency, beneficiary and date with an independent transaction record.
2. Reject reused references. A mismatch enters reconciliation. Require another authorized reviewer for manual posting.
3. Issue a receipt once matched. Notify the tenant of rejection or follow-up without disclosing other accounts.

**Terminal outcomes**  `VERIFIED` · `REJECTED` · `DUPLICATE` · `TRANSFERRED_TO_RECONCILIATION`

### AD06 · Reconcile M-Pesa exceptions

As an admin, I want to reconcile M-Pesa exceptions so I can account for missing, late or conflicting callbacks.

**Acceptance criteria**

1. Search by CheckoutRequestID, receipt, amount and date. Compare provider evidence with attempts and postings.
2. Match once or classify funds as unapplied. Investigate conflicting receipts and mismatched amounts. Prevent a late
   success from displacing another tenant.
3. Close with evidence of posting, confirmed failure, duplicate link or confirmed return. Keep unresolved funds visible
   and escalate overdue cases.

**Terminal outcomes**  `MATCHED` · `CONFIRMED_FAILED` · `DUPLICATE` · `RETURNED`

### AD07 · Review a concession or payment plan

As an admin, I want to review a concession or payment plan so I can make exceptions transparent and enforceable.

**Acceptance criteria**

1. Inspect invoice balance, proposed schedule, prior adjustments and approval limits. Reject self-approval.
2. Require separate authorization for discounts and write-offs. Capture tenant acceptance for a revised schedule.
3. Post an approved credit once or activate the agreed plan. A missed instalment creates follow-up on the remaining
   amount only.

**Terminal outcomes**  `APPROVED` · `REJECTED` · `WITHDRAWN` · `EXPIRED` · `SUPERSEDED`

### AD08 · Authorize repair costs

As an admin, I want to authorize repair costs so I can ensure the correct party bears the approved cost.

**Acceptance criteria**

1. Review the quote, supporting evidence, authority limit, proposed payer and alternative estimates.
2. Route above-limit requests to the landlord or authorized delegate. Obtain explicit tenant agreement for proposed
   tenant-funded work under this design.
3. Approve an exact ceiling, scope and expiry. Any material change invalidates unused authority and creates a new
   request.

**Terminal outcomes**  `APPROVED` · `REJECTED` · `EXPIRED` · `WITHDRAWN` · `SUPERSEDED`

### AD09 · Verify service completion

As an admin, I want to verify service completion so I can close a ticket only after evidence supports resolution.

**Acceptance criteria**

1. Review technician evidence and tenant feedback. If the tenant is silent, arrange independent verification.
2. If verification fails, retain the active ticket and assign another work order. If successful, record the verifier and
   close the ticket.
3. Keep CLOSED immutable. A recurrence creates a linked ticket. A contested outcome requires a dispute record.

**Terminal outcomes**  `VERIFIED` · `REWORK_REQUIRED` · `DISPUTE_TRANSFERRED`

### AD10 · Complete a vacation notice

As an admin, I want to complete a vacation notice so I can release possession without losing financial obligations.

**Acceptance criteria**

1. Validate the active notice, date, inspection, keys and outstanding responsibilities. Review short notice separately
   without automatic charges.
2. At actual departure, end the occupancy link, preserve historical tenant access and create one settlement. Default to
   AVAILABLE only when cleared.
3. Handle a withdrawal before completion atomically. A repeated completion cannot release a new occupant or create a
   second refund.

**Terminal outcomes**  `COMPLETED` · `WITHDRAWN`

### AD11 · Decide a dispute

As an admin, I want to decide a dispute so I can give both parties an evidence-based outcome.

**Acceptance criteria**

1. Assign a reviewer independent of the challenged action. Record parties, item, contested value, evidence and response
   deadline.
2. Protect undisputed amounts. Explain each finding and create any required adjustment, repair or refund instruction.
3. Record the decision separately from execution. Provide a linked review route for new evidence and track outstanding
   remedies.

**Terminal outcomes**  `UPHELD` · `PARTIALLY_UPHELD` · `DISMISSED` · `WITHDRAWN`

### AD12 · Approve deposit deductions and refunds

As an admin, I want to approve deposit deductions and refunds so I can return the correct amount to the correct party.

**Acceptance criteria**

1. Compare deposit ledger, inspection, agreed deductions, disputes and previous payments. Reserve the proposed amount
   against concurrent payouts.
2. Require independent approval of amount and masked destination. Recheck available funds and destination before
   submission.
3. A rejection releases the proposed reservation. An approval creates a payout obligation that remains open until
   confirmed or independently cancelled with reason.

**Terminal outcomes**  `APPROVED` · `REJECTED` · `WITHDRAWN` · `EXPIRED` · `SUPERSEDED`

### AD13 · Execute payouts and reversals

As an admin, I want to execute payouts and reversals so I can pay refunds, commissions and suppliers exactly once.

**Acceptance criteria**

1. Require an approved obligation, valid recipient, available amount and unique execution reference. Link reversals to
   the original receipt.
2. Query an uncertain result before retry. A definitive failure permits a linked new attempt. A destination change
   requires fresh approval.
3. Record provider confirmation and balanced entries. Retain the original receipt and issue an adjustment document for a
   reversal.

**Terminal outcomes**  `COMPLETED` · `FAILED` · `CANCELLED` · `TRANSFERRED_TO_RECONCILIATION`

### AD14 · Audit overdue work

As an admin, I want to audit overdue work so I can identify unowned commitments and unaccounted money.

**Acceptance criteria**

1. Filter by property, role, age, due date, amount and case type. Separate unresolved balances from completed actions.
2. Drill into status history, reviewer, evidence, linked cases and failed notifications. Restrict exports to authorized
   fields.
3. Log export filters and row count. Reassign overdue cases with a deadline and verify the receiving queue before
   closing the routing task.

**Terminal outcomes**  `EXPORTED` · `REASSIGNED` · `NO_ACTION_REQUIRED` · `FAILED`

## 8. Payment and approval implementation notes

### M-Pesa STK Push

1. Resolve the tenant from the authenticated account. Validate the invoice, unit, outstanding amount, payment purpose
   and currency. Display the masked number, amount and invoice before submission.
2. For POST /api/payments use paymentMethod MPESA, normalize the phone to the project's 2547… or 2541… format and leave
   transactionReference blank. Reuse a client-generated idempotency key across retries of this action. Reject a changed
   payload using the same key.
3. Persist the local attempt before calling the provider. When accepted, store CheckoutRequestID, return 202 and display
   PENDING. If the provider response is lost, reconcile the original request before initiating another charge.
4. For POST /mpesa/callback, correlate the checkout ID, validate provider evidence, amount and MpesaReceiptNumber before
   credit. Quarantine unknown, blank or conflicting success references. A duplicate success returns acknowledgement
   without another posting. A definitive cancellation or failure issues no receipt.
5. Support GET /api/payments/mpesa/query/{checkoutRequestId} for the owner or authorized reviewer. Apply the same
   posting rules to query results and callbacks. Protect both checkout IDs and receipt detail routes against
   cross-tenant access.
6. Commit payment, allocations, receipt and any eligible occupancy conversion together. Queue notifications after
   commit. If an attempt already transferred to reconciliation, post confirmed funds through the linked case, preserving
   the original attempt’s outcome.
7. If a later reversal is confirmed, preserve the receipt, create a linked counter-entry and issue a new receivable
   where appropriate. Never evict a tenant automatically because of a reversal.

### Amounts and approval versions

- Store exact monetary amounts in minor units with currency. Sum allocations and unapplied credit to the confirmed
  amount. Keep deposits, rent, utilities and commissions separately identifiable.
- A direct payment requires transactionReference. Use the proposed independent verification step before giving value. If
  the existing immediate-completion behaviour remains, document who supplies trusted proof and how duplicate references
  are prevented.
- A decision binds the subject ID, actor, request version, amount, currency, beneficiary, scope and expiry. Require
  reasons for rejection, override and cancellation. A changed amount or destination requires a fresh decision. Preserve
  earlier decisions and expire only unused authorization.
- Reserve refundable funds during approval and execution. Subtract prior confirmed refunds, pending commitments and
  approved deductions from the held amount before creating another payout. Never return a negative amount. Transfer
  excess valid charges to a separate receivable.
- A terminal record is read-only. Return the original response for an identical retry. Reject conflicting transitions
  with a conflict response and current state. Use a linked appeal, retry, correction or reversal with a fresh ID. Commit
  transfers only when the destination record, owner, balance and deadline exist.

### Worked tenancy in KES

| Event                                                        | Accounting result                                        | What the app shows                                                                         |
|--------------------------------------------------------------|----------------------------------------------------------|--------------------------------------------------------------------------------------------|
| Signed offer requires 30,000 deposit and 30,000 initial rent | 60,000 due across two lines                              | RESERVED, 60,000 outstanding                                                               |
| Verified deposit of 30,000                                   | 30,000 held separately, 30,000 rent due                  | Receipt 1, RESERVED under proposed policy                                                  |
| Same callback arrives again                                  | No change                                                | Same receipt                                                                               |
| Rent payments of 20,000 and 10,000                           | Rent balance falls to 10,000 and then zero               | Two more receipts. Convert once when move-in conditions are satisfied.                     |
| Tenant returns keys                                          | Possession ends. Deposit remains 30,000.                 | Notice COMPLETED. Settlement under review.                                                 |
| Proposed deductions total 5,000, including a disputed 2,000  | 3,000 accepted, 2,000 held for review, 25,000 undisputed | Issue a 25,000 refund instruction where partial release is allowed.                        |
| First payout fails, retry succeeds                           | Only one confirmed 25,000 payout                         | Failed attempt remains visible. Dispute still open.                                        |
| Reviewer allows only 500 of the disputed amount              | 1,500 additional refund, 3,500 total deductions          | After confirmation, 26,500 refunded plus 3,500 deducted equals 30,000. Settlement SETTLED. |

## 9. Android screens and acceptance tests

Each detail screen should show the reference, plain-language status, owner, date, next action, due time, reason and
linked records. Use server-supplied allowed actions and enforce permissions again on the server. Archive closed records
with download and follow-up actions. Keep financial and identity details out of notification previews.

| Home screen | Primary queues                                                    | Example next action                                               |
|-------------|-------------------------------------------------------------------|-------------------------------------------------------------------|
| Tenant      | Visits, offers, amount due, receipts, repairs, notice, settlement | “We’re checking your payment. You can leave this screen.”         |
| Agent       | Enquiries, today’s visits, expiring holds, applications, arrears  | “Confirm the visit or suggest another time.”                      |
| Caretaker   | Urgent faults, access windows, approved jobs, keys, inspections   | “Upload the revised quote before work continues.”                 |
| Admin       | Approvals, unmatched payments, disputes, payouts, overdue cases   | “A refund was approved. Check the failed payout before retrying.” |

### Cross-role tests

| ID   | Given and when                                                               | Expected outcome                                                                                                 |
|------|------------------------------------------------------------------------------|------------------------------------------------------------------------------------------------------------------|
| QA01 | A tenant changes a URL to another tenant’s receipt or viewing                | Access denied without disclosing the record. No mutation.                                                        |
| QA02 | Both hosts exist, then the agent is unassigned before the next booking       | First visit uses the agent. New booking uses the caretaker. Existing appointments require explicit reassignment. |
| QA03 | Tenant tries to confirm, reschedule or complete a viewing                    | Reject all three. Allow cancellation only while active.                                                          |
| QA04 | Two reviewers reserve the same available unit concurrently                   | One hold, one conflict, no charge to the losing applicant.                                                       |
| QA05 | Android loses connectivity after submission and repeats the request          | Same attempt and checkout reference. No duplicate prompt from the retry.                                         |
| QA06 | Query and callback report the same successful payment concurrently           | One ledger posting, one receipt, at most one occupancy conversion.                                               |
| QA07 | A successful callback lacks a receipt or has a mismatched amount             | No credit or occupancy change. An assigned investigation is visible.                                             |
| QA08 | Payment arrives after release and the unit belongs to someone else           | Preserve current assignment. Reconcile funds to the original payer for credit or return.                         |
| QA09 | A caretaker submits a repair quote and tries to approve it                   | Deny self-approval. A higher revised quote cannot use the earlier decision.                                      |
| QA10 | Tenant disputes work before closure, then reports a recurrence after closure | First case returns to work after verification. The recurrence gets a new linked ticket.                          |
| QA11 | A notice is filed 29 days ahead, exactly 30 days ahead, or yesterday         | Flag only 29 days. Accept 30 without flag. Reject past dates and duplicate active notices.                       |
| QA12 | Withdrawal and completion arrive together                                    | One terminal result wins. Release and settlement occur only if completion wins.                                  |
| QA13 | Two admins attempt the same refund while a payout is uncertain               | Reserve funds once. Block the second execution until reconciliation.                                             |
| QA14 | User switches role or property while an offline action is queued             | Recheck current authorization and record version. Reject stale actions and clear inaccessible cached details.    |
| QA15 | A notification fails after a valid approval                                  | Approval remains recorded. Retry delivery separately and retain the in-app decision.                             |
| QA16 | No one verifies a repair or resolves missing funds before deadline           | Escalate to the backup owner. Show overdue duration. Never infer repair success or payment failure from silence. |

**Definition of done.** For each story test the successful outcome, the applicable rejection or timeout, a forbidden
actor, concurrent or repeated submission and an attempted edit after closure. Log record ID, prior and new state, server
time, actor, role, property, reason, version and correlation ID. Confirm each affected role sees the same outcome and
every outstanding amount has an owner.
