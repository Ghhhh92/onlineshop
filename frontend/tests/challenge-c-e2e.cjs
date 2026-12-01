// Real end-to-end regression for Challenge C (payment / address / logistics / after-sale), no mock:
// hits a real Spring Boot backend through the Vite dev proxy (/api -> 127.0.0.1:8000).
// Assumes a freshly started backend (empty DB) and Vite dev server on localhost:5173.
//   Usage: node tests/challenge-c-e2e.cjs   (E2E_BASE defaults to http://localhost:5173)
//
// Covers: US-46 支付（含失败重试）, US-48 收货地址, US-49/50 发货与物流,
//         US-51 确认收货, US-52 售后申请, US-53 售后结果处理.
const { chromium } = require("playwright");
const assert = require("node:assert/strict");

(async () => {
  const browser = await chromium.launch({ headless: true });
  const base = process.env.E2E_BASE || "http://localhost:5173";
  try {
    const sellerCtx = await browser.newContext();
    const customerCtx = await browser.newContext();
    const seller = await sellerCtx.newPage();
    const customer = await customerCtx.newPage();
    seller.setDefaultTimeout(12000);
    customer.setDefaultTimeout(12000);
    const errors = [];
    for (const p of [seller, customer]) p.on("pageerror", (e) => errors.push(e.message));

    // 1. 卖家登录 + 发布商品
    await seller.goto(`${base}/seller/login`);
    await seller.getByLabel("用户名", { exact: true }).fill("admin");
    await seller.getByLabel("密码", { exact: true }).fill("123456");
    await seller.getByRole("button", { name: "登录工作台" }).click();
    await seller.waitForURL("**/seller/admin");

    await seller.goto(`${base}/seller/publish`);
    await seller.getByLabel("商品名称", { exact: true }).fill("E2E C 台灯");
    await seller.getByRole("spinbutton").first().fill("35");
    await seller.getByRole("spinbutton").nth(1).fill("5");
    await seller.getByRole("button", { name: "确认发布" }).click();
    await seller.waitForURL("**/seller/products");

    // 2. 客户注册
    await customer.goto(`${base}/customer/register`);
    await customer.getByLabel("用户名", { exact: true }).fill("e2e王五");
    await customer.getByLabel("密码", { exact: true }).fill("abc12345");
    await customer.getByLabel("确认密码", { exact: true }).fill("abc12345");
    await customer.getByLabel("联系电话", { exact: true }).fill("13800002222");
    await customer.getByLabel("默认交易地点", { exact: true }).fill("图书馆门口");
    await customer.locator("form").getByRole("button", { name: "注册" }).click();
    await customer.waitForURL("**/customer/orders");

    // 3. US-48 新增收货地址（首个自动设为默认）
    await customer.goto(`${base}/customer/address`);
    await customer.getByText("还没有收货地址").waitFor();
    await customer.getByRole("button", { name: "新增地址" }).click();
    await customer.getByLabel("收货人", { exact: true }).fill("王五");
    await customer.getByLabel("联系电话", { exact: true }).fill("13800002222");
    await customer.getByLabel("省市区", { exact: true }).fill("浙江省 杭州市 西湖区");
    await customer.getByLabel("详细地址", { exact: true }).fill("浙大路 1 号");
    await customer.getByRole("button", { name: "保存" }).click();
    await customer.getByText("默认", { exact: true }).waitFor();

    // 4. 商品详情 → 加入购物车
    await customer.goto(`${base}/`);
    await customer.getByText("E2E C 台灯", { exact: true }).click();
    await customer.waitForURL("**/product/**");
    await customer.getByRole("button", { name: "加入购物车" }).click();

    // 5. 购物车 → 去下单（弹窗选地址）→ 确认下单 → 收银台
    await customer.goto(`${base}/customer/cart`);
    await customer.getByText("E2E C 台灯", { exact: true }).waitFor();
    await customer.locator(".el-table__row").first().locator(".el-checkbox").click();
    await customer.getByRole("button", { name: "去下单" }).click();
    await customer.getByRole("button", { name: "确认下单" }).click();

    // 6. US-46 收银台：先模拟失败（订单留在待支付），再支付成功
    await customer.waitForURL("**/customer/checkout/**");
    await customer.getByText("收银台").waitFor();
    await customer.getByRole("button", { name: "模拟支付失败" }).click();
    await customer.getByText("已模拟支付失败").waitFor();
    await customer.locator(".el-radio").filter({ hasText: "支付宝" }).click();
    await customer.getByRole("button", { name: "确认支付（模拟成功）" }).click();
    await customer.waitForURL("**/customer/orders**");
    await customer.locator(".el-tag").filter({ hasText: "已支付" }).first().waitFor();

    // 7. 卖家：确认 → 备货完成 → 发货（填物流）→ 追加物流节点
    await seller.goto(`${base}/seller/orders`);
    await seller.getByText("e2e王五", { exact: true }).waitFor();
    await seller.getByRole("button", { name: "确认", exact: true }).click();
    await seller.getByRole("button", { name: "备货完成" }).click();
    await seller.getByRole("button", { name: "发货", exact: true }).click();
    await seller.getByLabel("物流公司", { exact: true }).fill("顺丰速运");
    await seller.getByLabel("物流单号", { exact: true }).fill("SF9876543210");
    await seller.getByRole("button", { name: "确认发货" }).click();
    await seller.getByRole("button", { name: "更新物流" }).click();
    await seller.getByLabel("节点状态", { exact: true }).fill("运输中");
    await seller.getByLabel("节点描述", { exact: true }).fill("已到达杭州中转站");
    await seller.getByRole("button", { name: "追加节点" }).click();
    await seller.getByText("已到达杭州中转站").waitFor();
    await seller.getByRole("button", { name: "关闭", exact: true }).click();

    // 8. US-50 客户查看物流 → US-51 确认收货
    await customer.goto(`${base}/customer/orders`);
    await customer.locator(".el-tag").filter({ hasText: "开始发货" }).first().waitFor();
    await customer.getByRole("button", { name: "查看物流" }).click();
    await customer.getByText("SF9876543210").waitFor();
    await customer.keyboard.press("Escape");
    await customer.getByRole("button", { name: "确认收货" }).click();
    await customer.locator(".el-message-box .el-button--primary").click();
    await customer.locator(".el-tag").filter({ hasText: "交易完成" }).first().waitFor();

    // 9. US-52 客户发起售后
    await customer.goto(`${base}/customer/orders`);
    await customer.getByRole("button", { name: "申请售后" }).first().click();
    await customer.waitForURL("**/customer/after-sale/apply/**");
    await customer.getByLabel("申请标题", { exact: true }).fill("商品有瑕疵");
    await customer.getByLabel("问题描述", { exact: true }).fill("台灯底座有划痕，申请退货");
    await customer.getByRole("button", { name: "提交申请" }).click();
    await customer.waitForURL("**/customer/after-sale");
    await customer.getByText("已提交").first().waitFor();

    // 10. US-53 卖家录入结果（退货）→ 申请转已处理
    await seller.goto(`${base}/seller/after-sales`);
    await seller.getByText("e2e王五", { exact: true }).waitFor();
    await seller.getByRole("button", { name: "录入结果" }).click();
    await seller.locator(".el-dialog").filter({ hasText: "录入售后结果" }).locator(".el-select").click();
    await seller.getByRole("option", { name: "退货" }).click();
    await seller.getByRole("button", { name: "保存结果" }).click();
    await seller.getByText("已处理").first().waitFor();

    assert.deepEqual(errors, []);
    console.log(
      "PASS: publish -> address -> cart checkout -> pay(fail then success) -> confirm/prepare/ship -> logistics -> confirm receipt -> after-sale apply -> seller result; no page errors",
    );
    await sellerCtx.close();
    await customerCtx.close();
  } finally {
    await browser.close();
  }
})().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
