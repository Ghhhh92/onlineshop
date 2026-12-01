export const ORDER_STATUS = {
  PENDING: { text: '客户下单', type: 'primary' },
  UNPAID: { text: '待支付', type: 'warning' },
  PAID: { text: '已支付', type: 'success' },
  CONFIRMED: { text: '商家确认', type: 'warning' },
  PREPARED: { text: '备货完成', type: 'warning' },
  SHIPPED: { text: '开始发货', type: 'info' },
  COMPLETED: { text: '交易完成', type: 'success' },
  CANCELED: { text: '已取消', type: 'info' },
}

export function orderStatusText(status) {
  return ORDER_STATUS[status]?.text || status || '未知'
}

export function orderStatusType(status) {
  return ORDER_STATUS[status]?.type || 'info'
}

export function canPay(status) {
  return status === 'PENDING' || status === 'UNPAID'
}

export function customerCanCancel(status) {
  return ['PENDING', 'UNPAID', 'PAID', 'CONFIRMED', 'PREPARED'].includes(status)
}

export function sellerCanCancel(status) {
  return ['PENDING', 'UNPAID', 'PAID', 'CONFIRMED', 'PREPARED', 'SHIPPED'].includes(status)
}

export function canConfirmReceipt(status) {
  return status === 'SHIPPED'
}

export function canApplyAfterSale(status) {
  return ['PAID', 'CONFIRMED', 'PREPARED', 'SHIPPED', 'COMPLETED'].includes(status)
}

export function showLogistics(status) {
  return status === 'SHIPPED' || status === 'COMPLETED'
}