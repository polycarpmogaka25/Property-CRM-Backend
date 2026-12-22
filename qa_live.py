import json
import requests
import threading
import uuid

BASE = "http://localhost:8080"
PASSWORD = "StrongP@ss1234!"
SESS = requests.Session()
results = []

def call(name, method, path, token=None, json_body=None, headers=None, expected=None):
    h = dict(headers or {})
    if token:
        h["Authorization"] = "Bearer " + token
    r = SESS.request(method, BASE + path, json=json_body, headers=h, timeout=20)
    body = r.text
    try:
        body = r.json()
    except Exception:
        pass
    ok = r.status_code in (expected if isinstance(expected, (list, tuple)) else [expected])
    results.append((name, r.status_code, body, ok))
    print(f"{name}: {r.status_code} {'PASS' if ok else 'FAIL'}")
    return r

def login(email):
    r = call("login " + email, "POST", "/api/users/login", json_body={"email": email, "password": PASSWORD if email != "admin@projectx.test" else "Admin@12345"}, expected=[200])
    return r.json()["token"] if r.status_code == 200 else None

def me(token):
    r = call("me", "GET", "/api/users/me", token=token, expected=200)
    return r.json()

# Phase 1
tenant1_payload = {"email":"tenant1@projectx.test","password":PASSWORD,"fullName":"Tenant One","phoneNumber":"+254700000011","role":"TENANT","unitNumber":"KH-A102"}
call("T01 stale register", "POST", "/api/users/register", headers={"Authorization":"Bearer invalid.token.here"}, json_body=tenant1_payload, expected=201)
call("T01 bad phone", "POST", "/api/users/register", json_body={**tenant1_payload,"email":"bad-phone@projectx.test","phoneNumber":"254700000011"}, expected=400)
for role in ["ADMIN","AGENT","CARETAKER","LANDLORD"]:
    call("privilege "+role, "POST", "/api/users/register", json_body={**tenant1_payload,"email":role.lower()+"@projectx.test","role":role}, expected=403)
call("duplicate tenant1", "POST", "/api/users/register", json_body=tenant1_payload, expected=409)
tenant2_payload = {"email":"tenant2@projectx.test","password":PASSWORD,"fullName":"Tenant Two","phoneNumber":"+254700000012","role":"TENANT","unitNumber":"KH-A102"}
call("register tenant2", "POST", "/api/users/register", json_body=tenant2_payload, expected=201)

admin = login("admin@projectx.test")
tenant1 = login("tenant1@projectx.test")
tenant2 = login("tenant2@projectx.test")
landlord = login("landlord@projectx.test")
admin2 = login("admin2@projectx.test")
agent = login("agent@projectx.test")
caretaker = login("caretaker@projectx.test")

tenant1_profile = me(tenant1)
tenant1_id = tenant1_profile["id"]
tenant2_profile = me(tenant2)
tenant2_id = tenant2_profile["id"]
landlord_profile = me(landlord)
landlord_id = landlord_profile["id"]
admin2_profile = me(admin2)
admin2_id = admin2_profile["id"]
agent_profile = me(agent)
agent_id = agent_profile["id"]
caretaker_profile = me(caretaker)
caretaker_id = caretaker_profile["id"]

# Phase 2 properties
p1 = call("create property1", "POST", "/api/properties", token=admin,
          json_body={"propertyCode":"KH","name":"Kilimani Heights","location":"Nairobi","description":"Test property","emergencyPhone":"+254700000099","landlordId":landlord_id,
                     "units":[
                         {"unitNumber":"KH-A102","unitType":"ONE_BEDROOM","rentMinor":3000000,"depositMinor":3000000,"currency":"KES","readyForListing":False},
                         {"unitNumber":"KH-A103","unitType":"ONE_BEDROOM","rentMinor":2500000,"depositMinor":2500000,"currency":"KES","readyForListing":False}]},
          expected=201).json()
property1_id = p1["id"]
unit1a = next(u for u in p1["units"] if u["unitNumber"]=="KH-A102")
unit1b = next(u for u in p1["units"] if u["unitNumber"]=="KH-A103")
unit1a_id = unit1a["id"]; unit1b_id = unit1b["id"]

p2 = call("create property2", "POST", "/api/properties", token=admin,
          json_body={"propertyCode":"KC","name":"Kileleshwa Court","location":"Nairobi","landlordId":landlord_id,
                     "units":[{"unitNumber":"KC-B201","unitType":"ONE_BEDROOM","rentMinor":2000000,"depositMinor":2000000,"currency":"KES","readyForListing":False}]},
          expected=201).json()
property2_id = p2["id"]
unit2a_id = p2["units"][0]["id"]

call("duplicate unit", "POST", f"/api/properties/{property1_id}/units", token=admin,
     json_body={"unitNumber":"KH-A102","unitType":"ONE_BEDROOM","rentMinor":3000000,"depositMinor":3000000,"currency":"KES","readyForListing":False}, expected=[409,400])

# invitations
def invite(email, role, property_id, limit=0, financial=False, departure=False):
    r=call("invite "+email,"POST","/api/invitations",token=admin,
           json_body={"email":email,"role":role,"propertyId":property_id,"approvalLimitMinor":limit,"financialAuthority":financial,"canCompleteDeparture":departure,"expiresAt":"2027-01-31T23:59:59Z"},expected=201)
    return r.json()["token"]

landlord_invite=invite("landlord@projectx.test","LANDLORD",property1_id)
admin2_invite=invite("admin2@projectx.test","ADMIN",property1_id,5000000,True,True)
agent_invite=invite("agent@projectx.test","AGENT",property1_id)
caretaker_invite=invite("caretaker@projectx.test","CARETAKER",property1_id,0,False,False)
caretaker2_invite=invite("caretaker@projectx.test","CARETAKER",property2_id,0,False,False)

def accept(token, name, phone):
    return call("accept "+name,"POST","/api/invitations/accept",
                json_body={"token":token,"fullName":name,"phoneNumber":phone,"password":PASSWORD},expected=200)
accept(landlord_invite,"Landlord User","+254700000003")
admin2_accept=accept(admin2_invite,"Second Administrator","+254700000002")
agent_accept=accept(agent_invite,"Property Agent","+254700000004")
caretaker_accept=accept(caretaker_invite,"Property Caretaker","+254700000005")
accept(caretaker2_invite,"Property Caretaker","+254700000005")

# relogin assignments
agent = login("agent@projectx.test"); caretaker = login("caretaker@projectx.test")
admin2 = login("admin2@projectx.test")

# listing
v1=call("submit listing1","POST",f"/api/units/{unit1a_id}/listing-versions",token=agent,
        json_body={"rentMinor":3000000,"depositMinor":3000000,"currency":"KES"},expected=201).json()
version1_id=v1["id"]
call("agent self approve","PATCH",f"/api/units/listing-versions/{version1_id}/decision",token=agent,json_body={"decision":"APPROVED","reason":"self"},expected=403)
call("approve before ready","PATCH",f"/api/units/listing-versions/{version1_id}/decision",token=admin2,json_body={"decision":"APPROVED","reason":"ready gate"},expected=409)
for uid in [unit1a_id,unit1b_id,unit2a_id]:
    call("clear unit","POST",f"/api/vacation-notices/units/{uid}/clearance",token=caretaker,json_body={"ready":True,"notes":"Clear"},expected=200)
call("approve listing","PATCH",f"/api/units/listing-versions/{version1_id}/decision",token=admin2,json_body={"decision":"APPROVED","reason":"Independent approval"},expected=200)
call("public available","GET","/api/units/available?propertyName=Kilimani&maxRentMinor=3500000",expected=200)

# Phase 3 viewing
view1=call("book viewing1","POST","/api/viewings",token=tenant1,
           json_body={"propertyId":property1_id,"unitId":unit1a_id,"scheduledAt":"2026-12-28T09:00:00Z","notes":"Primary viewing"},expected=201).json()
view1_id=view1["id"]
call("overlap viewing","POST","/api/viewings",token=tenant1,json_body={"propertyId":property1_id,"unitId":unit1a_id,"scheduledAt":"2026-12-28T09:15:00Z"},expected=409)
call("past viewing","POST","/api/viewings",token=tenant1,json_body={"propertyId":property1_id,"unitId":unit1a_id,"scheduledAt":"2026-12-01T09:00:00Z"},expected=400)
view2=call("caretaker fallback viewing","POST","/api/viewings",token=tenant1,json_body={"propertyId":property2_id,"unitId":unit2a_id,"scheduledAt":"2026-12-28T11:00:00Z"},expected=201).json()
call("tenant2 list viewings","GET","/api/viewings",token=tenant2,expected=200)
call("cross tenant cancel","PATCH",f"/api/viewings/{view1_id}/status",token=tenant2,json_body={"status":"CANCELLED","notes":"Cross tenant"},expected=403)
for status in ["CONFIRMED","RESCHEDULED","COMPLETED"]:
    body={"status":status,"notes":"guard"}
    if status=="RESCHEDULED": body["rescheduledAt"]="2026-12-30T11:00:00Z"
    call("tenant forbidden "+status,"PATCH",f"/api/viewings/{view1_id}/status",token=tenant1,json_body=body,expected=403)
call("host reschedule","PATCH",f"/api/viewings/{view1_id}/status",token=agent,json_body={"status":"RESCHEDULED","rescheduledAt":"2026-12-30T11:00:00Z","notes":"Reschedule proposed"},expected=200)
call("host revert pending","PATCH",f"/api/viewings/{view1_id}/status",token=agent,json_body={"status":"PENDING","notes":"invalid revert"},expected=400)
call("tenant accept reschedule","PATCH",f"/api/viewings/{view1_id}/status",token=tenant1,json_body={"status":"CONFIRMED","notes":"accepted"},expected=200)
call("host complete","PATCH",f"/api/viewings/{view1_id}/status",token=agent,json_body={"status":"COMPLETED","notes":"Viewing completed"},expected=200)
call("update completed","PATCH",f"/api/viewings/{view1_id}/status",token=agent,json_body={"status":"CANCELLED","notes":"late update"},expected=409)
fresh=call("fresh unit1b viewing","POST","/api/viewings",token=tenant2,json_body={"propertyId":property1_id,"unitId":unit1b_id,"scheduledAt":"2026-12-29T10:00:00Z"},expected=201).json()
fresh_id=fresh["id"]
call("cancel fresh","PATCH",f"/api/viewings/{fresh_id}/status",token=tenant2,json_body={"status":"CANCELLED","notes":"cancel"},expected=200)
call("cancel fresh again","PATCH",f"/api/viewings/{fresh_id}/status",token=tenant2,json_body={"status":"CANCELLED","notes":"again"},expected=409)

# Phase 4 reservation race
barrier=threading.Barrier(2)
race=[]
def reserve(name, token, tenant_id):
    barrier.wait()
    r=requests.post(BASE+f"/api/units/{unit1a_id}/reserve",headers={"Authorization":"Bearer "+token},json={"tenantId":tenant_id,"expiresAt":"2027-01-31T23:59:59Z","reason":"Race"},timeout=20)
    race.append((name,r.status_code,r.text))
threads=[threading.Thread(target=reserve,args=("tenant1",agent,tenant1_id)),threading.Thread(target=reserve,args=("tenant2",admin2,tenant2_id))]
for t in threads:t.start()
for t in threads:t.join()
print("reservation race:", [(n,s) for n,s,_ in race])
if not any(s==201 for _,s,_ in race):
    raise RuntimeError("reservation race produced no 201")

me1=me(tenant1)
call("tenant2 viewing reserved unit","POST","/api/viewings",token=tenant2,json_body={"propertyId":property1_id,"unitId":unit1a_id,"scheduledAt":"2026-12-31T10:00:00Z"},expected=409)

# Ensure tenant1 holds unit1a
if me1.get("reservation") is None:
    call("reset reserve tenant1","POST",f"/api/units/{unit1a_id}/reserve",token=agent,json_body={"tenantId":tenant1_id,"expiresAt":"2027-01-31T23:59:59Z","reason":"Reset"},expected=201)

# Phase 5 deposit
dep_payload={"unitId":unit1a_id,"invoiceId":str(uuid.uuid4()),"purpose":"MOVE_IN_DEPOSIT","paymentMethod":"MPESA","amountMinor":3000000,"currency":"KES","phoneNumber":"+254700000011","transactionReference":""}
dep=call("deposit initiate","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-dep-001"},json_body=dep_payload,expected=202).json()
dep_id=dep["id"]; checkout=dep["checkoutRequestId"]
dep_replay=call("deposit replay","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-dep-001"},json_body=dep_payload,expected=202).json()
call("deposit changed replay","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-dep-001"},json_body={**dep_payload,"amountMinor":2900000},expected=409)
call("mpesa blank receipt disallowed","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-ref-001"},json_body={**dep_payload,"transactionReference":"BAD-REF","amountMinor":1000},expected=400)

call("tenant2 dep get","GET",f"/api/payments/{dep_id}",token=tenant2,expected=403)
call("tenant2 dep query","GET",f"/api/payments/mpesa/query/{checkout}",token=tenant2,expected=403)

bad_payload={"unitId":unit1a_id,"invoiceId":str(uuid.uuid4()),"purpose":"MOVE_IN_DEPOSIT","paymentMethod":"MPESA","amountMinor":100000,"currency":"KES","phoneNumber":"+254700000011","transactionReference":""}
bad=call("bad missing receipt initiate","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-bad-001"},json_body=bad_payload,expected=202).json()
callback_missing={"Body":{"stkCallback":{"CheckoutRequestID":bad["checkoutRequestId"],"ResultCode":0,"ResultDesc":"Success","CallbackMetadata":{"Item":[]}}}}
call("missing receipt callback","POST","/mpesa/callback",headers={"Authorization":"Bearer expired"},json_body=callback_missing,expected=200)

bad2_payload={**bad_payload,"amountMinor":200000}
bad2=call("bad amount initiate","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-bad-002"},json_body=bad2_payload,expected=202).json()
callback_amount={"Body":{"stkCallback":{"CheckoutRequestID":bad2["checkoutRequestId"],"ResultCode":0,"ResultDesc":"Success","CallbackMetadata":{"Item":[{"Name":"Amount","Value":150},{"Name":"MpesaReceiptNumber","Value":"BADAMOUNT"}]}}}}
call("amount mismatch callback","POST","/mpesa/callback",json_body=callback_amount,expected=200)

fail_payload={**bad_payload,"amountMinor":300000}
fail=call("failed callback initiate","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-fail-001"},json_body=fail_payload,expected=202).json()
call("failed mpesa callback","POST","/mpesa/callback",json_body={"Body":{"stkCallback":{"CheckoutRequestID":fail["checkoutRequestId"],"ResultCode":1032,"ResultDesc":"Request cancelled by user"}}},expected=200)

callback_dep={"Body":{"stkCallback":{"CheckoutRequestID":checkout,"ResultCode":0,"ResultDesc":"Success","CallbackMetadata":{"Item":[{"Name":"Amount","Value":30000},{"Name":"MpesaReceiptNumber","Value":"UAB123DEP1"}]}}}}
def callback():
    r=requests.post(BASE+"/mpesa/callback",headers={"Authorization":"Bearer expired"},json=callback_dep,timeout=20)
    race.append(("callback",r.status_code,r.text))
race=[]
threads=[threading.Thread(target=callback),threading.Thread(target=callback)]
for t in threads:t.start()
for t in threads:t.join()
print("deposit callback race:", [(n,s) for n,s,_ in race])

# reconciliation
open_cases=call("open reconciliation","GET","/api/reconciliation?status=OPEN",token=admin,expected=200).json()

# split rent callbacks
def rent_part(amount, key, receipt):
    p={**dep_payload,"invoiceId":str(uuid.uuid4()),"purpose":"MOVE_IN_RENT","amountMinor":amount}
    x=call("rent initiate "+key,"POST","/api/payments",token=tenant1,headers={"Idempotency-Key":key},json_body=p,expected=202).json()
    cb={"Body":{"stkCallback":{"CheckoutRequestID":x["checkoutRequestId"],"ResultCode":0,"ResultDesc":"Success","CallbackMetadata":{"Item":[{"Name":"Amount","Value":amount//100},{"Name":"MpesaReceiptNumber","Value":receipt}]}}}}
    call("rent callback "+key,"POST","/mpesa/callback",headers={"Authorization":"Bearer expired"},json_body=cb,expected=200)
rent_part(2000000,"idem-rent-001","UAB123RNT1")
rent_part(1000000,"idem-rent-002","UAB123RNT2")

# direct bank
bank=call("bank initiate","POST","/api/payments",token=tenant1,headers={"Idempotency-Key":"idem-bank-001"},
          json_body={"unitId":unit1a_id,"invoiceId":str(uuid.uuid4()),"purpose":"UTILITY","paymentMethod":"BANK_TRANSFER","amountMinor":500000,"currency":"KES","phoneNumber":"+254700000011","transactionReference":"KCB-TXN-99881"},expected=202).json()
call("tenant self verify","POST",f"/api/payments/{bank['id']}/verify-direct",token=tenant1,json_body={"decision":"VERIFIED","reason":"self"},expected=403)
call("admin2 verify bank","POST",f"/api/payments/{bank['id']}/verify-direct",token=admin2,json_body={"decision":"VERIFIED","reason":"Matched against KCB statement"},expected=200)
call("profile occupied","GET","/api/users/me",token=tenant1,expected=200)

# Phase 6 maintenance
call("tenant2 wrong-unit maintenance","POST","/api/maintenance",token=tenant2,json_body={"unitId":unit1a_id,"priority":"HIGH","category":"PLUMBING","description":"Leak","accessWindow":"Weekdays 09:00-17:00"},expected=403)
ticket=call("tenant1 report leak","POST","/api/maintenance",token=tenant1,json_body={"unitId":unit1a_id,"priority":"HIGH","category":"PLUMBING","description":"Plumbing leak","accessWindow":"Weekdays 09:00-17:00"},expected=201).json()
ticket_id=ticket["id"]
wo=call("caretaker triage","POST",f"/api/maintenance/{ticket_id}/triage",token=caretaker,expected=201).json()
wo_id=wo["id"]
q1=call("quote above ceiling","POST",f"/api/maintenance/{ticket_id}/quotes",token=caretaker,json_body={"supplier":"Nairobi Plumbers","totalMinor":6000000,"payer":"LANDLORD","validUntil":"2027-01-15T23:59:59Z","tenantConsented":False},expected=201).json()
call("caretaker quote self approve","PATCH",f"/api/maintenance/quotes/{q1['id']}/decision",token=caretaker,json_body={"decision":"APPROVED","reason":"self"},expected=403)
call("admin2 above ceiling","PATCH",f"/api/maintenance/quotes/{q1['id']}/decision",token=admin2,json_body={"decision":"APPROVED","reason":"too high"},expected=403)
q2=call("quote tenant no consent","POST",f"/api/maintenance/{ticket_id}/quotes",token=caretaker,json_body={"supplier":"Nairobi Plumbers","totalMinor":350000,"payer":"TENANT","validUntil":"2027-01-15T23:59:59Z","tenantConsented":False},expected=201).json()
call("tenant consent missing","PATCH",f"/api/maintenance/quotes/{q2['id']}/decision",token=admin2,json_body={"decision":"APPROVED","reason":"consent missing"},expected=409)
q3=call("quote landlord","POST",f"/api/maintenance/{ticket_id}/quotes",token=caretaker,json_body={"supplier":"Nairobi Plumbers","totalMinor":350000,"payer":"LANDLORD","validUntil":"2027-01-15T23:59:59Z","tenantConsented":False},expected=201).json()
call("approve landlord quote","PATCH",f"/api/maintenance/quotes/{q3['id']}/decision",token=admin2,json_body={"decision":"APPROVED","reason":"within ceiling"},expected=200)
call("complete work order","PATCH",f"/api/maintenance/work-orders/{wo_id}/complete",token=caretaker,json_body={"actualCostMinor":350000,"evidenceUrls":"https://cdn.projectx.test/leak-fixed.jpg"},expected=200)
call("tenant feedback","POST",f"/api/maintenance/{ticket_id}/feedback",token=tenant1,json_body={"feedback":"Still dripping"},expected=200)
call("fail verification","PATCH",f"/api/maintenance/{ticket_id}/verify",token=admin2,json_body={"passed":False,"notes":"Drip persists","closureReason":"REWORK"},expected=200)
rework=call("rework complete","PATCH",f"/api/maintenance/work-orders/{wo_id}/complete",token=caretaker,json_body={"actualCostMinor":350000,"evidenceUrls":"https://cdn.projectx.test/leak-fixed-2.jpg"},expected=200)
call("pass verification","PATCH",f"/api/maintenance/{ticket_id}/verify",token=admin2,json_body={"passed":True,"notes":"Resolved","closureReason":"RESOLVED"},expected=200)
for endpoint in ["triage","quotes","verify"]:
    if endpoint=="triage":
        r=call("closed triage","POST",f"/api/maintenance/{ticket_id}/triage",token=caretaker,expected=409)
    elif endpoint=="quotes":
        r=call("closed quote","POST",f"/api/maintenance/{ticket_id}/quotes",token=caretaker,json_body={"supplier":"X","totalMinor":100,"payer":"LANDLORD","validUntil":"2027-01-15T23:59:59Z","tenantConsented":False},expected=409)
    else:
        r=call("closed verify","PATCH",f"/api/maintenance/{ticket_id}/verify",token=admin2,json_body={"passed":True,"closureReason":"RESOLVED"},expected=409)
call("recurrence","POST",f"/api/maintenance/{ticket_id}/recurrence",token=tenant1,json_body={"description":"Leak recurred"},expected=201)

# Phase 7 vacation
call("past vacation","POST","/api/vacation-notices",token=tenant1,json_body={"unitId":unit1a_id,"intendedMoveOutDate":"2026-12-21","reason":"Move out"},expected=400)
notice29=call("29 day vacation","POST","/api/vacation-notices",token=tenant1,json_body={"unitId":unit1a_id,"intendedMoveOutDate":"2027-01-20","reason":"Move out"},expected=201).json()
call("duplicate notice","POST","/api/vacation-notices",token=tenant1,json_body={"unitId":unit1a_id,"intendedMoveOutDate":"2027-01-20","reason":"Duplicate"},expected=409)
withdraw=call("withdraw 29","PATCH",f"/api/vacation-notices/{notice29['id']}",token=tenant1,json_body={"status":"WITHDRAWN","notes":"Plan changed"},expected=200).json()
call("modify withdrawn","PATCH",f"/api/vacation-notices/{notice29['id']}",token=tenant1,json_body={"status":"WITHDRAWN","notes":"again"},expected=409)
notice30=call("30 day vacation","POST","/api/vacation-notices",token=tenant1,json_body={"unitId":unit1a_id,"intendedMoveOutDate":"2027-01-21","reason":"Move out"},expected=201).json()
final_notice_id=notice30["id"]

# race withdrawal vs completion
race2=[]
barrier=threading.Barrier(2)
def notice_update(name, token, body):
    barrier.wait()
    r=requests.patch(BASE+f"/api/vacation-notices/{final_notice_id}",headers={"Authorization":"Bearer "+token},json=body,timeout=20)
    race2.append((name,r.status_code,r.text))
t1=threading.Thread(target=notice_update,args=("withdraw",tenant1,{"status":"WITHDRAWN","notes":"Withdraw"}))
t2=threading.Thread(target=notice_update,args=("complete",admin2,{"status":"COMPLETED","notes":"Complete"}))
t1.start();t2.start();t1.join();t2.join()
print("notice race:", [(n,s) for n,s,_ in race2])
withdrew=any(n=="withdraw" and s==200 for n,s,_ in race2)
if withdrew:
    notice30=call("fresh 30 notice","POST","/api/vacation-notices",token=tenant1,json_body={"unitId":unit1a_id,"intendedMoveOutDate":"2027-01-21","reason":"Move out"},expected=201).json()
    final_notice_id=notice30["id"]
    completed=call("complete fresh notice","PATCH",f"/api/vacation-notices/{final_notice_id}",token=admin2,json_body={"status":"COMPLETED","notes":"Complete cleanly"},expected=200).json()
else:
    completed=next((json.loads(t) for n,s,t in race2 if n=="complete"),None)

call("unit1a available hidden","GET","/api/units/available?propertyName=Kilimani",expected=200)
if isinstance(completed,dict) and "settlementId" in completed:
    settlement_id=completed["settlementId"]
else:
    settlement_id=None

# Phase 8 settlement
if settlement_id:
    ob=call("approve first refund","POST",f"/api/settlements/{settlement_id}/approve-refund",token=admin2,
            json_body={"approvedDeductionsMinor":300000,"disputedMinor":200000,"refundMinor":2500000,"maskedDestination":"MPESA ****0011","proposedById":caretaker_id},expected=201).json()
    ob1_id=ob["id"]
    call("self approve refund","POST",f"/api/settlements/{settlement_id}/approve-refund",token=admin2,json_body={"approvedDeductionsMinor":300000,"disputedMinor":200000,"refundMinor":2500000,"maskedDestination":"MPESA ****0011","proposedById":admin2_id},expected=403)
    call("overreserve refund","POST",f"/api/settlements/{settlement_id}/approve-refund",token=admin2,json_body={"approvedDeductionsMinor":300000,"disputedMinor":200000,"refundMinor":100000,"maskedDestination":"MPESA ****0011","proposedById":caretaker_id},expected=409)
    payout_race=[]
    barrier=threading.Barrier(2)
    def execute(ref):
        barrier.wait()
        r=requests.post(BASE+f"/api/settlements/obligations/{ob1_id}/execute",headers={"Authorization":"Bearer "+admin2},json={"executionReference":ref},timeout=20)
        payout_race.append((r.status_code,r.text))
    ts=[threading.Thread(target=execute,args=("exec-ref-001",)),threading.Thread(target=execute,args=("exec-ref-002",))]
    for t in ts:t.start()
    for t in ts:t.join()
    print("payout race:", [s for s,_ in payout_race])
    success_attempt=next((json.loads(t)["id"] for s,t in payout_race if s==202),None)
    if success_attempt:
        call("confirm payout failed","POST",f"/api/settlements/payouts/{success_attempt}/confirm",token=admin2,json_body={"succeeded":False,"failureReason":"Safaricom timeout"},expected=200)
        retry=call("retry payout","POST",f"/api/settlements/obligations/{ob1_id}/execute",token=admin2,json_body={"executionReference":"exec-ref-003"},expected=202).json()
        call("confirm payout success","POST",f"/api/settlements/payouts/{retry['id']}/confirm",token=admin2,json_body={"succeeded":True,"providerReceipt":"REFUND-MPESA-01"},expected=200)

print("QA SUMMARY")
for name,status,body,ok in results:
    print(json.dumps({"test":name,"status":status,"ok":ok,"body":body},default=str)[:800])
