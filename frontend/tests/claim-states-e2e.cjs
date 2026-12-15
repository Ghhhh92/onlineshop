// 迭代 6 认领页界面取证（真实后端 + Vite，无 mock）。
// 前置：后端 localhost:8000（空库 H2 或 MySQL），Vite localhost:5173。
// 用法：node tests/claim-states-e2e.cjs
// 产出：docs/test/迭代6-Agent+测试成果/截图/01~05*.png
const { chromium, request } = require("playwright");
const path = require("node:path");
const fs = require("node:fs");
const crypto = require("node:crypto");

const base = process.env.E2E_BASE || "http://localhost:5173";
const apiBase = process.env.API_BASE || "http://localhost:8000";
const shotDir = process.env.SHOT_DIR || path.resolve(__dirname, "../../docs/test/迭代6-Agent+测试成果/截图");
const AUTH = { Authorization: "Bearer group3-agent-key", "API-Version": "2026-11-19" };
const PHONE = "13812345678";

async function expectOk(response, label) {
  if (!response.ok()) {
    throw new Error(`${label} 失败：HTTP ${response.status()} ${await response.text()}`);
  }
  return response.json();
}

(async () => {
  fs.mkdirSync(shotDir, { recursive: true });
  const api = await request.newContext({ baseURL: apiBase });
  let browser;
  try {
    // 1. 卖家发布一件商品
    await expectOk(await api.post("/api/seller/login", {
      data: { username: "admin", password: "123456" },
    }), "卖家登录");
    const published = await expectOk(await api.post("/api/product/publish", {
      data: { name: "认领演示保温杯", price: 89, stock: 5, sku: "SKU-CLAIM-SHOT", attributes: { 容量: "500ml" } },
    }), "发布商品");
    const productId = published.data.id;

    // 2. 智能体创建购物车并完成结算，拿到订单认领链接
    const cart = await expectOk(await api.post("/checkout_sessions", {
      headers: { ...AUTH, "Idempotency-Key": crypto.randomUUID() },
      data: {
        line_items: [{ id: `P-${productId}`, quantity: 2 }],
        buyer: { id: "shot-buyer", name: "张三", phone: PHONE },
      },
    }), "创建结算会话");
    const completed = await expectOk(await api.post(`/checkout_sessions/${cart.id}/complete`, {
      headers: { ...AUTH, "Idempotency-Key": crypto.randomUUID() },
      data: {},
    }), "完成结算");
    const permalink = completed.order.permalink_url;
    const token = permalink.substring(permalink.lastIndexOf("/") + 1);

    browser = await chromium.launch({ headless: true });
    const viewport = { width: 1280, height: 900 };

    // 3. 匿名态
    const ownerCtx = await browser.newContext({ viewport, baseURL: base });
    const owner = await ownerCtx.newPage();
    await owner.goto(`${base}/claim/${token}`);
    await owner.getByText("订单认领", { exact: true }).waitFor();
    await owner.getByText("待认领", { exact: true }).waitFor();
    await owner.screenshot({ path: path.join(shotDir, "01-认领页-未登录.png"), fullPage: true });

    // 4. 待认领态（已登录，需输入手机号后四位）
    await expectOk(await ownerCtx.request.post(`${base}/api/customer/register`, {
      data: { username: "shot_owner", password: "abc12345", phone: PHONE, defaultLocation: "食堂" },
    }), "注册认领人");
    await owner.reload();
    await owner.getByText("待认领", { exact: true }).waitFor();
    await owner.getByPlaceholder("收货手机号后四位").waitFor();
    await owner.getByRole("button", { name: "认领订单" }).waitFor();
    await owner.screenshot({ path: path.join(shotDir, "02-认领页-已登录待认领.png"), fullPage: true });

    // 5. 认领成功后的「我的订单」
    await owner.getByPlaceholder("收货手机号后四位").fill(PHONE.substring(7));
    await owner.getByRole("button", { name: "认领订单" }).click();
    await owner.waitForURL("**/customer/orders**");
    await owner.locator(".el-tag").filter({ hasText: "待支付" }).first().waitFor();
    await owner.screenshot({ path: path.join(shotDir, "03-认领成功-我的订单.png"), fullPage: true });

    // 6. 已认领态（认领人再次打开认领页）
    await owner.goto(`${base}/claim/${token}`);
    await owner.getByText("已认领", { exact: true }).waitFor();
    await owner.getByRole("button", { name: "进入我的订单" }).waitFor();
    await owner.screenshot({ path: path.join(shotDir, "04-认领页-已认领.png"), fullPage: true });

    // 7. 已认领态（其他买家登录查看，提示已被其他买家认领）
    const otherCtx = await browser.newContext({ viewport, baseURL: base });
    await expectOk(await otherCtx.request.post(`${base}/api/customer/register`, {
      data: { username: "shot_other", password: "abc12345", phone: "13800009999", defaultLocation: "食堂" },
    }), "注册其他买家");
    const other = await otherCtx.newPage();
    await other.goto(`${base}/claim/${token}`);
    await other.getByText("该订单已被其他买家认领，当前账号不能操作。").waitFor();
    await other.screenshot({ path: path.join(shotDir, "05-认领页-其他买家视角.png"), fullPage: true });

    console.log(`PASS 认领三态截图已输出到 ${shotDir}`);
  } finally {
    await api.dispose();
    if (browser) await browser.close();
  }
})().catch((error) => {
  console.error(error);
  process.exit(1);
});
