# 测试用例清单 · 迭代 5（挑战需求 C）

- 项目：在线购物系统（第 3 组）
- 负责人：叶文锦（测试）
- 范围：挑战需求 C 共 8 条（US-46～US-53：线上支付 / 待支付取消与超时 / 收货地址 / 发货物流 / 物流查询 / 确认收货 / 售后申请 / 售后结果处理）
- 说明：本轮采用 **REST Assured 接口测试**（随机端口 + H2，真实 HTTP，无 mock），新增 `OrderPaymentApiTest`、`AddressLogisticsAfterSaleApiTest` 两个接口测试类；订单 7 状态机单测由高佳豪随 V7 更新。

## 0. 结论速览（8 条逐条对）

| 需求 | 故事 | 自动化覆盖 | 说明 |
| --- | --- | --- | --- |
| US-46 订单线上支付 | 支付成功/失败重试 | ✅ 接口测试 | `OrderPaymentApiTest` |
| US-47 待支付取消与超时 | 取消 / 24h 超时 / 预占 | ✅ 接口测试 | `OrderPaymentApiTest` |
| US-48 收货地址管理 | 增删改 / 默认 / 快照 | ✅ 接口测试 | `AddressLogisticsAfterSaleApiTest` |
| US-49 发货与物流单号 | 填物流发货 | ✅ 接口测试 | 同上 |
| US-50 物流状态查询 | 节点追加与查询 | ✅ 接口测试 | 同上 |
| US-51 确认收货 | 确认收货扣库存 | ✅ 接口测试 | `OrderPaymentApiTest` |
| US-52 售后申请 | 单件发起 / 状态约束 | ✅ 接口测试 | `AddressLogisticsAfterSaleApiTest` |
| US-53 售后结果处理 | 退货回补 / 退款对账 | ✅ 接口测试 | 同上 |

## 1. US-46 订单线上支付

| 用例 | 场景 | 预期结果 | 映射 |
| --- | --- | --- | --- |
| TC-PAY-01 | 发起支付 | 订单转「待支付」，返回支付单号 | `startPaymentCreatesUnpaidOrder` |
| TC-PAY-02 | 支付成功 | 订单转「已支付」，记录支付方式与时间 | `paymentSuccessTransitionsToPaid` |
| TC-PAY-03 | 支付失败后重试成功 | 失败留在「待支付」，可重新发起并成功 | `paymentFailureStaysUnpaidThenRetrySucceeds` |
| TC-PAY-04 | 未支付不能确认 | 卖家确认返回 400 | `unpaidOrderCannotBeConfirmed` |
| TC-PAY-05 | 未登录下单/支付 401 | 401 | `requireLogin` |

## 2. US-47 待支付取消与超时（含库存预占）

| 用例 | 场景 | 预期结果 | 映射 |
| --- | --- | --- | --- |
| TC-RES-01 | 下单预占库存 | 库存不变、预占增加、可用减少 | `placeOrderReservesStock` |
| TC-RES-02 | 预占防超卖 | 可用不足时整单拦截 | `reservationPreventsOverselling` |
| TC-RES-03 | 待支付取消 | 转「已取消」，释放预占 | `cancelUnpaidReleasesReservation` |
| TC-RES-04 | 已支付取消 | 转「已取消」，写退款记录 | `cancelPaidOrderWritesRefund` |
| TC-RES-05 | 24 小时超时 | 自动取消并释放预占 | `timeoutCancelsUnpaidOrder` |

## 3. US-48 收货地址管理

| 用例 | 场景 | 预期结果 | 映射 |
| --- | --- | --- | --- |
| TC-ADDR-01 | 首个地址默认 | 自动设为默认 | `firstAddressBecomesDefault` |
| TC-ADDR-02 | 设默认切换 | 其余地址取消默认 | `setDefaultSwitches` |
| TC-ADDR-03 | 删默认顺延 | 自动顺延一个默认 | `deleteDefaultPromotesNext` |
| TC-ADDR-04 | 无地址下单 | 400「请先添加收货地址」 | `placeOrderWithoutAddressFails` |
| TC-ADDR-05 | 下单地址快照 | 后续改默认不影响历史订单 | `orderKeepsAddressSnapshot` |

## 4. US-49 / US-50 发货与物流

| 用例 | 场景 | 预期结果 | 映射 |
| --- | --- | --- | --- |
| TC-LOG-01 | 发货必填物流 | 缺物流 400，填写后转「开始发货」 | `shipRequiresLogisticsInfo` |
| TC-LOG-02 | 追加并查询物流节点 | 节点按时间展示 | `appendAndQueryLogisticsNodes` |

## 5. US-51 确认收货

| 用例 | 场景 | 预期结果 | 映射 |
| --- | --- | --- | --- |
| TC-RECEIPT-01 | 确认收货扣减 | 转「交易完成」，预占转实际扣减 | `confirmReceiptDeductsStock` |

## 6. US-52 / US-53 售后申请与结果

| 用例 | 场景 | 预期结果 | 映射 |
| --- | --- | --- | --- |
| TC-AS-01 | 已支付订单发起售后 | 申请单「已提交」 | `submitAfterSale` |
| TC-AS-02 | 待支付不可申请售后 | 400「当前订单状态不可申请售后」 | `aftersaleRequiresPaidOrder` |
| TC-AS-03 | 售后退货回补库存 | 确认收货后库存 +N 回补 | `afterSaleReturnRestocks` |
| TC-AS-04 | 售后退款对账 | 生成退款记录，金额 = 明细金额 | `afterSaleRefundWritesRefundRecord` |
| TC-AS-05 | 明细 id 与可售后列表契约 | 明细带 id；发起售后后从 `afterSaleItems` 移除 | `orderDetailExposesItemIdForAfterSale`（随 PR #29 新增契约补齐） |

## 7. 状态机（7 态流转，高佳豪）

| 覆盖 | 映射 |
| --- | --- |
| 七态正常推进 + 未支付不能确认 + 跳过拦截 + 客户/商家取消边界 + 终态 | `OrderStateMachineTest`（已更新到 7 态） |

## 8. 待办与缺陷登记

1. ~~后端接口测试~~ ✅ 已补：`OrderPaymentApiTest`（11 用例）、`AddressLogisticsAfterSaleApiTest`（11 用例），共 23 个 REST Assured 接口用例。
2. ~~全量回归~~ ✅ `mvn clean test`：**297 用例全绿**，见执行记录。
3. ~~前端 E2E~~ ✅ 已补：`frontend/tests/challenge-c-e2e.cjs`（真实后端无 mock，覆盖 下单 → 地址 → 支付失败重试 → 确认/备货/发货 → 物流 → 确认收货 → 售后申请 → 售后结果），已跑通。
4. ~~跨分支依赖~~ ✅ 已消除：前端分支携带的 `OrderItemInfo.id` 改动已随 PR #29 合入 main；并补充用例 `orderDetailExposesItemIdForAfterSale` 守护该契约。

| 编号 | 现象 | 根因 | 状态 |
| --- | --- | --- | --- |
| DEFECT-01 | 全量回归中 `ProductImageTest` 3 失败 9 错误（`DirectoryNotEmptyException: test-uploads/after-sale`）；单独跑却全绿 | 售后图片存于 `test-uploads/after-sale/{客户id}/` 子目录，`ProductImageTest` 的清理与计数只处理平铺文件；`OrderLifecycleTest` 上传售后图片后目录残留 | ✅ 已修复（清理改递归删除，计数只统计文件） |
