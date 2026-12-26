#!/usr/bin/env python3
"""Live smoke test for the HaoYiDa jshERP dev deployment.

Requires HAOYIDA_USER and HAOYIDA_PASSWORD. The script uses the normal captcha
login API: it requests /user/randomImage, reads that fresh captcha from Redis
(only for this automated test) and submits the normal login payload. It does
not disable captcha or alter business data.
"""
import hashlib
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request

ORIGIN = os.environ.get("HAOYIDA_ORIGIN", "http://127.0.0.1").rstrip("/")
API = ORIGIN + "/jshERP-boot"


def call(path, body=None, token=None):
    headers = {"Accept": "application/json"}
    if token:
        headers["X-Access-Token"] = token
    data = None
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(API + path, data=data, headers=headers)
    with urllib.request.urlopen(request, timeout=30) as response:
        if response.status != 200:
            raise AssertionError("HTTP %s for %s" % (response.status, path))
        payload = json.loads(response.read().decode("utf-8"))
    return payload


def assert_unauthenticated(path, method="GET", body=None):
    headers = {"Accept": "application/json"}
    data = None
    if body is not None:
        data = json.dumps(body).encode("utf-8")
        headers["Content-Type"] = "application/json"
    request = urllib.request.Request(API + path, data=data, headers=headers, method=method)
    try:
        urllib.request.urlopen(request, timeout=30)
    except urllib.error.HTTPError as error:
        text = error.read().decode("utf-8", "replace")
        assert error.code == 500 and "loginOut" in text, (path, error.code, text[:160])
    else:
        raise AssertionError("%s %s accepted an unauthenticated request" % (method, path))


def collect_keys(value):
    keys = set()
    if isinstance(value, dict):
        for key, child in value.items():
            keys.add(key)
            keys.update(collect_keys(child))
    elif isinstance(value, list):
        for child in value:
            keys.update(collect_keys(child))
    return keys


def main():
    user = os.environ["HAOYIDA_USER"]
    password = os.environ["HAOYIDA_PASSWORD"]
    origin_html = urllib.request.urlopen(ORIGIN + "/", timeout=30).read().decode("utf-8")
    assert "<div id=app>" in origin_html or '<div id="app">' in origin_html, "Vue entry missing"
    health = call("/haoyida/health")
    assert health["status"] == "UP", health

    # The admin HTML is intentionally public (static UI only), but data APIs must reject
    # requests without the user session token.
    admin_html = urllib.request.urlopen(API + "/haoyida-admin.html", timeout=30).read().decode("utf-8")
    assert "耗易达工作台" in admin_html and "quick-nav" in admin_html, "admin page missing"
    protected_gets = [
        "/haoyida/customer-price/list",
        "/haoyida/customer-term/list",
        "/haoyida/customer-term/credit-status?customerId=58",
        "/haoyida/order-profit/sales-out?number=XSCK00000000675",
        "/haoyida/order-profit/summary",
        "/haoyida/order-profit/by-customer",
        "/haoyida/order-profit/by-product",
        "/haoyida/order-profit/by-warehouse",
        "/haoyida/order-profit/by-company",
        "/haoyida/order-cost/list?salesOutNumber=XSCK00000000687",
        "/haoyida/operating-expense/list",
        "/haoyida/operating-expense/summary",
        "/haoyida/delivery-note/data?number=XSCK00000000680",
        "/haoyida/company/list",
        "/haoyida/company/active",
        "/haoyida/company/available",
        "/haoyida/company/members",
        "/haoyida/cost-pool/status",
    ]
    for protected_path in protected_gets:
        assert_unauthenticated(protected_path)
    assert_unauthenticated("/haoyida/order-profit/calculate", "POST",
                           {"netSalesAmount": 1, "productCost": 0})

    captcha = call("/user/randomImage")
    assert captcha["code"] == 200 and captcha["data"]["uuid"], "captcha endpoint failed"
    uuid = captcha["data"]["uuid"]
    cli_env = os.environ.copy()
    result = subprocess.run(
        ["redis-cli", "--raw", "GET", "captcha_codes:" + uuid],
        env=cli_env, capture_output=True, text=True, timeout=30, check=True,
    )
    code = result.stdout.strip()
    assert code and len(code) <= 16, "captcha not found in Redis (REDISCLI_AUTH set?)"

    # The frontend hashes the password before submitting; the server keeps that contract.
    payload = {
        "loginName": user,
        "password": hashlib.md5(password.encode("utf-8")).hexdigest(),
        "code": code,
        "uuid": uuid,
    }
    login = call("/user/login", payload)
    assert login["code"] == 200 and login["data"].get("token"), login
    token = login["data"]["token"]

    session = call("/user/getUserSession", token=token)
    assert session["code"] == 200, session
    session_user = session["data"]["user"]
    assert session_user["loginName"] == user, session_user

    materials = call("/material/list?currentPage=1&pageSize=1", token=token)
    units = call("/unit/list?currentPage=1&pageSize=1", token=token)
    assert materials["code"] == 200 and materials["data"]["total"] >= 1, materials
    assert units["code"] == 200 and units["data"]["total"] >= 1, units
    prices = call("/haoyida/customer-price/list", token=token)
    credit = call("/haoyida/customer-term/credit-status?customerId=58", token=token)
    companies = call("/haoyida/company/list", token=token)
    active_company = call("/haoyida/company/active", token=token)
    available_companies = call("/haoyida/company/available", token=token)
    company_members = call("/haoyida/company/members", token=token)
    profit = call("/haoyida/order-profit/calculate", {
        "netSalesAmount": 500, "productCost": 400, "deliveryFee": 30, "otherDirectFee": 10,
    }, token=token)
    assert prices["code"] == 200 and isinstance(prices["data"], list), prices
    assert companies["code"] == 200 and isinstance(companies["data"], list) and len(companies["data"]) >= 1, companies
    assert active_company["code"] == 200 and active_company["data"]["companyId"], active_company
    assert available_companies["code"] == 200 and isinstance(available_companies["data"], list), available_companies
    assert active_company["data"]["companyId"] in [c["id"] for c in available_companies["data"]], available_companies
    assert company_members["code"] == 200 and isinstance(company_members["data"], list), company_members
    assert credit["code"] == 200 and "outstanding" in credit["data"], credit
    assert credit["data"].get("companyId") == active_company["data"]["companyId"], credit
    assert "openOrderAmount" in credit["data"], credit
    assert isinstance(credit["data"].get("openOrders"), list), credit
    assert credit["data"].get("openOrderCount") == len(credit["data"]["openOrders"]), credit
    assert profit["code"] == 200 and profit["data"]["contributionProfit"] == 60, profit
    assert profit["data"]["finalNetProfit"] is False, profit
    summary = call("/haoyida/order-profit/summary?groupBy=month", token=token)
    assert summary["code"] == 200 and isinstance(summary["data"]["rows"], list), summary
    assert summary["data"]["totals"]["salesOutCount"] >= 1, summary
    audited_summary = call("/haoyida/order-profit/summary?groupBy=month&onlyAudited=true", token=token)
    assert audited_summary["code"] == 200 and audited_summary["data"]["onlyAudited"] is True, audited_summary
    assert audited_summary["data"]["totals"]["salesOutCount"] <= summary["data"]["totals"]["salesOutCount"], audited_summary
    by_product = call("/haoyida/order-profit/by-product", token=token)
    assert by_product["code"] == 200 and isinstance(by_product["data"]["rows"], list), by_product
    assert by_product["data"]["finalNetProfit"] is False, by_product
    by_warehouse = call("/haoyida/order-profit/by-warehouse", token=token)
    assert by_warehouse["code"] == 200 and isinstance(by_warehouse["data"]["rows"], list), by_warehouse
    assert by_warehouse["data"]["finalNetProfit"] is False, by_warehouse
    by_company = call("/haoyida/order-profit/by-company", token=token)
    assert by_company["code"] == 200 and isinstance(by_company["data"]["rows"], list), by_company
    assert by_company["data"]["finalNetProfit"] is False, by_company
    assert "operatingExpense" in by_company["data"]["totals"], by_company
    assert "managementResultAfterOperatingExpense" in by_company["data"]["totals"], by_company
    opex = call("/haoyida/operating-expense/summary?beginDate=2026-12-01&endDate=2026-12-31", token=token)
    assert opex["code"] == 200 and "totalAmount" in opex["data"], opex
    assert opex["data"]["finalNetProfit"] is False, opex
    assert opex["data"].get("companyId") == active_company["data"]["companyId"], opex
    note = call("/haoyida/delivery-note/data?number=XSCK00000000680", token=token)
    assert note["code"] == 200 and note["data"]["containsPrice"] is False, note
    assert note["data"]["printCopies"] == 3 and len(note["data"]["items"]) >= 1, note
    forbidden_note_keys = {"unitPrice", "allPrice", "price", "discount", "discountMoney",
                           "discountLastMoney", "amount", "debt", "taxMoney", "taxLastMoney"}
    assert not (collect_keys(note["data"]) & forbidden_note_keys), "delivery note leaked price keys"

    print("SMOKE_OK login=%s user=%s materials=%s units=%s health=%s extensions=OK profitSummary=OK" % (
        session_user["loginName"], session_user["username"],
        materials["data"]["total"], units["data"]["total"], health["status"]))


if __name__ == "__main__":
    try:
        main()
    except Exception as exc:  # one concise failure line for operators/CI
        print("SMOKE_FAIL: %s: %s" % (type(exc).__name__, exc), file=sys.stderr)
        sys.exit(1)
