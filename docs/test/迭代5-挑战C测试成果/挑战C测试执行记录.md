# 测试执行记录 · 迭代 5（挑战需求 C 全量回归）

- 负责人：叶文锦（测试）
- 日期：2026-12-01
- 执行方式：`cd backend && mvn clean test`（H2 内存库 + Flyway V1～V9 建表，无需 MySQL）
- 汇总：**Tests run: 296, Failures: 0, Errors: 0, Skipped: 0**（BUILD SUCCESS）

## 一、本轮新增用例（叶文锦）

本轮按要求改用 **REST Assured 接口测试**（`@SpringBootTest(RANDOM_PORT)` 随机端口 + H2，真实 HTTP，不使用 mock），新增两个接口测试类：

| 测试类 | 覆盖需求 | 用例数 | 说明 |
| --- | --- | --- | --- |
| `api.OrderPaymentApiTest` | US-46 / US-47 / US-51 | 11 | 发起支付、支付成功、失败重试、未支付不能确认、待支付取消、已支付取消退款、24h 超时、库存预占防超卖、确认收货扣减、未登录 401 |
| `api.AddressLogisticsAfterSaleApiTest` | US-48 / US-49 / US-50 / US-52 / US-53 | 11 | 地址默认与顺延、下单地址快照、发货必填物流、物流节点追加查询、售后申请与状态约束、退货回补、退款对账 |

- 本轮新增 **22** 个用例，全部通过。
- 全量构成：存量 274 + 本轮新增 22 = **296**。

## 二、挑战 C 相关测试类明细

| 测试类 | 作者 | 覆盖需求 | 用例数 | 结果 |
| --- | --- | --- | --- | --- |
| `OrderPaymentApiTest` | 叶文锦 | US-46 / US-47 / US-51 | 11 | ✅ 通过（本轮新增） |
| `AddressLogisticsAfterSaleApiTest` | 叶文锦 | US-48～US-50 / US-52 / US-53 | 11 | ✅ 通过（本轮新增） |
| `OrderStateMachineTest` | 高佳豪 | 7 态流转与取消边界 | 17 | ✅ 通过 |
| `OrderLifecycleTest` | 高佳豪 | 订单全流程 + 地址快照 + 售后图片 | 17 | ✅ 通过 |
| `OrderQueryTest` | 叶文锦 | 订单查询/校验 | 9 | ✅ 通过 |

## 三、运行中发现问题并修复

全量回归第一次执行时出现 **3 失败 + 12 错误**，逐个定位如下：

| 问题 | 根因 | 处理 |
| --- | --- | --- |
| 我新增的接口测试污染后续测试类 | REST Assured 走真实 HTTP，**不受测试事务回滚保护**，数据真实落库；只在 `@BeforeEach` 清库，跑完最后一个用例仍留有 customer / address 等数据，导致后面的 `ChallengeSchemaMapperTest`（`customer.username` 唯一约束冲突）与 `OrderLifecycleTest.defaultAddressAndOrderSnapshot`（查到 2 条地址）失败 | 在 `ChallengeCApiTest` 增加 `@AfterEach` 清理，前后各清一次 |
| **缺陷 DEFECT-01（存量）**：`ProductImageTest` 3 失败 9 错误，`DirectoryNotEmptyException: test-uploads/after-sale` | 挑战 C 的售后图片存在 `test-uploads/after-sale/{客户id}/` 子目录，而 `ProductImageTest` 的清理只删平铺文件、`savedFiles()` 也只数平铺条目。`OrderLifecycleTest` 上传售后图片后（文件不随事务回滚），再跑 `ProductImageTest` 必失败——**单独跑 `ProductImageTest` 全绿，跟在其后跑必崩** | 修复测试代码：清理改递归删除，`savedFiles()` 只统计普通文件 |

修复后全量重跑：**296 用例全绿**。

## 四、结论

挑战需求 C 的 8 条需求（US-46～US-53）后端接口均有自动化覆盖并全量通过（296 用例），出口标准第 2 条「后端自动化用例全绿」满足。

尚未完成：**前端 E2E**。仓库暂无收银台、地址、物流、售后页面与路由（前端由林炜博负责），待前端落地后补 `challenge-c-e2e.cjs`。
