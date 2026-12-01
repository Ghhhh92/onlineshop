# 测试执行记录 · 迭代 5（挑战需求 C 全量回归）

- 负责人：叶文锦（测试）
- 日期：2026-12-01
- 执行方式：`cd backend && mvn clean test`（H2 内存库 + Flyway V1～V9 建表，无需 MySQL）
- 汇总：**Tests run: 297, Failures: 0, Errors: 0, Skipped: 0**（BUILD SUCCESS）

## 一、本轮新增用例（叶文锦）

本轮按要求改用 **REST Assured 接口测试**（`@SpringBootTest(RANDOM_PORT)` 随机端口 + H2，真实 HTTP，不使用 mock），新增两个接口测试类：

| 测试类 | 覆盖需求 | 用例数 | 说明 |
| --- | --- | --- | --- |
| `api.OrderPaymentApiTest` | US-46 / US-47 / US-51 | 11 | 发起支付、支付成功、失败重试、未支付不能确认、待支付取消、已支付取消退款、24h 超时、库存预占防超卖、确认收货扣减、未登录 401 |
| `api.AddressLogisticsAfterSaleApiTest` | US-48 / US-49 / US-50 / US-52 / US-53 | 12 | 地址默认与顺延、下单地址快照、发货必填物流、物流节点追加查询、售后申请与状态约束、退货回补、退款对账 |

- 本轮新增 **23** 个用例，全部通过。
- 全量构成：存量 274 + 本轮新增 23 = **297**（后续 main 合入前端 PR 未新增后端用例）。

## 二、挑战 C 相关测试类明细

| 测试类 | 作者 | 覆盖需求 | 用例数 | 结果 |
| --- | --- | --- | --- | --- |
| `OrderPaymentApiTest` | 叶文锦 | US-46 / US-47 / US-51 | 11 | ✅ 通过（本轮新增） |
| `AddressLogisticsAfterSaleApiTest` | 叶文锦 | US-48～US-50 / US-52 / US-53 | 12 | ✅ 通过（本轮新增） |
| `OrderStateMachineTest` | 高佳豪 | 7 态流转与取消边界 | 17 | ✅ 通过 |
| `OrderLifecycleTest` | 高佳豪 | 订单全流程 + 地址快照 + 售后图片 | 17 | ✅ 通过 |
| `OrderQueryTest` | 叶文锦 | 订单查询/校验 | 9 | ✅ 通过 |

## 三、运行中发现问题并修复

全量回归第一次执行时出现 **3 失败 + 12 错误**，逐个定位如下：

| 问题 | 根因 | 处理 |
| --- | --- | --- |
| 我新增的接口测试污染后续测试类 | REST Assured 走真实 HTTP，**不受测试事务回滚保护**，数据真实落库；只在 `@BeforeEach` 清库，跑完最后一个用例仍留有 customer / address 等数据，导致后面的 `ChallengeSchemaMapperTest`（`customer.username` 唯一约束冲突）与 `OrderLifecycleTest.defaultAddressAndOrderSnapshot`（查到 2 条地址）失败 | 在 `ChallengeCApiTest` 增加 `@AfterEach` 清理，前后各清一次 |
| **缺陷 DEFECT-01（存量）**：`ProductImageTest` 3 失败 9 错误，`DirectoryNotEmptyException: test-uploads/after-sale` | 挑战 C 的售后图片存在 `test-uploads/after-sale/{客户id}/` 子目录，而 `ProductImageTest` 的清理只删平铺文件、`savedFiles()` 也只数平铺条目。`OrderLifecycleTest` 上传售后图片后（文件不随事务回滚），再跑 `ProductImageTest` 必失败——**单独跑 `ProductImageTest` 全绿，跟在其后跑必崩** | 清理改递归删除已由 main 的 PR #28 修复（`af92665`）；本分支保留 `savedFiles()` 只统计普通文件的补充修正 |

修复后全量重跑：**297 用例全绿**。

## 四、前端联调 E2E（真实后端，无 mock）

- 脚本：`frontend/tests/challenge-c-e2e.cjs`（Playwright + 真实 Spring Boot + H2 + Vite dev server）
- 结果：**PASS**（`publish -> address -> cart checkout -> pay(fail then success) -> confirm/prepare/ship -> logistics -> confirm receipt -> after-sale apply -> seller result; no page errors`）
- 覆盖链路：

| 步骤 | 需求 | 断言 |
| --- | --- | --- |
| 卖家发布商品 | — | 商品上架 |
| 客户注册 → 新增收货地址 | US-48 | 首个地址自动为默认 |
| 详情加购 → 购物车选地址下单 | US-48 / US-36(B) | 进入收银台 |
| 收银台先模拟支付失败、再换支付宝支付成功 | US-46 | 失败留在待支付，成功转「已支付」 |
| 卖家确认 → 备货完成 → 填物流发货 → 追加物流节点 | US-49 | 状态转「开始发货」，节点可见 |
| 客户查看物流 → 确认收货 | US-50 / US-51 | 物流单号可见；订单转「交易完成」 |
| 客户申请售后（标题/描述） | US-52 | 申请单「已提交」 |
| 卖家录入退货结果 | US-53 | 申请转「已处理」 |

> 运行前提：前端包含挑战 C 页面、后端包含 `OrderItemInfo.id` 字段。两者均已随 PR #29（`feat/linweibo-challenge-c-frontend`）合入 main，**在 main 上即可运行本 E2E**。

## 五、跨分支依赖（已消除）

前端分支 `feat/linweibo-challenge-c-frontend` 曾一并修改后端 DTO `OrderItemInfo`（增加 `id`，售后申请用）。该分支已于 2026-12-01 通过 PR #29 合入 main，后端改动与前端一起进了主干，依赖已消除。

同时该 PR 附带将「卖家售后处理说明」改为选填（仅前端校验规则变化，后端不变）。

针对新增的 `OrderItemInfo.id` 契约，补充了用例 `orderDetailExposesItemIdForAfterSale`：订单明细带 id、`afterSaleItems` 与明细 id 对应、已发起售后后该明细从 `afterSaleItems` 移除（前端据此控制「申请售后」按钮）。

## 六、结论

挑战需求 C 的 8 条需求（US-46～US-53）接口测试与前端 E2E 均已覆盖并通过：后端全量回归 **297 用例全绿**，前端全链路 E2E **PASS**，出口标准第 1、2 条满足。
