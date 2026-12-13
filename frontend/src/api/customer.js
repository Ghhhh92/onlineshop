import http from '@/utils/http'

/** 客户注册（成功后即登录） */
export function register(data) {
  return http.post('/customer/register', data)
}

/** 客户登录 */
export function login(data) {
  return http.post('/customer/login', data)
}

/** 当前登录客户 */
export function getMe() {
  return http.get('/customer/me')
}

/** 退出登录 */
export function logout() {
  return http.post('/customer/logout')
}

/** 收藏列表（分页，按收藏时间倒序） */
export function getFavorites(params) {
  return http.get('/customer/favorite', { params })
}

/** 收藏商品（幂等去重） */
export function addFavorite(productId) {
  return http.post('/customer/favorite', { productId })
}

/** 取消收藏 */
export function removeFavorite(productId) {
  return http.delete(`/customer/favorite/${productId}`)
}

/** 购物车列表（数组） */
export function getCart() {
  return http.get('/customer/cart')
}

/** 加入购物车，同商品累加数量 */
export function addCart(productId, quantity = 1) {
  return http.post('/customer/cart', { productId, quantity })
}

/** 修改购物车数量，传 0 等同删除 */
export function updateCart(id, quantity) {
  return http.put(`/customer/cart/${id}`, { quantity })
}

/** 移出购物车 */
export function removeCart(id) {
  return http.delete(`/customer/cart/${id}`)
}

/** 购物车多选转收藏 */
export function cartToFavorite(cartItemIds) {
  return http.post('/customer/cart/to-favorite', { cartItemIds })
}

/** 购物车多选下单，可选收货地址 */
export function cartCheckout(cartItemIds, addressId) {
  return http.post('/customer/cart/checkout', { cartItemIds, addressId })
}

/** 直接下单（不经购物车），可选收货地址 */
export function createOrder(productId, quantity, addressId) {
  return http.post('/customer/order', { productId, quantity, addressId })
}

/** 我的订单（分页，可按状态筛选） */
export function getOrderList(params) {
  return http.get('/customer/order/list', { params })
}

/** 我的订单详情 */
export function getOrderDetail(id) {
  return http.get(`/customer/order/${id}`)
}

/** 订单认领页摘要（未登录也可查看脱敏信息） */
export function getClaim(token) {
  return http.get(`/claim/${encodeURIComponent(token)}`)
}

/** 登录后认领订单 */
export function claimOrder(token, phoneLast4) {
  return http.post(`/claim/${encodeURIComponent(token)}`, { phoneLast4 })
}

/** 给已生成订单补填/修改收货地址 */
export function updateOrderAddress(orderId, data) {
  return http.post(`/customer/order/${orderId}/address`, data)
}

/** 客户取消订单（开始发货前） */
export function cancelCustomerOrder(id) {
  return http.post(`/customer/order/${id}/cancel`)
}

/** 客户确认收货 */
export function confirmReceipt(id) {
  return http.post(`/customer/order/${id}/confirm-receipt`)
}

/** 客户查看订单物流与节点 */
export function getOrderLogistics(id) {
  return http.get(`/customer/order/${id}/logistics`)
}

/** 发起支付：PENDING -> UNPAID */
export function startPayment(orderId, method) {
  return http.post(`/customer/order/${orderId}/payment`, { method })
}

/** 模拟支付结果 */
export function confirmPayment(orderId, paymentNo, success) {
  return http.post(`/customer/order/${orderId}/payment/confirm`, { paymentNo, success })
}

/** 查询当前支付单 */
export function getPayment(orderId) {
  return http.get(`/customer/order/${orderId}/payment`)
}

/** 收货地址列表 */
export function getAddresses() {
  return http.get('/customer/address/list')
}

/** 新增收货地址 */
export function addAddress(data) {
  return http.post('/customer/address', data)
}

/** 编辑收货地址 */
export function updateAddress(id, data) {
  return http.put(`/customer/address/${id}`, data)
}

/** 删除收货地址 */
export function deleteAddress(id) {
  return http.delete(`/customer/address/${id}`)
}

/** 设为默认收货地址 */
export function setDefaultAddress(id) {
  return http.post(`/customer/address/${id}/default`)
}

/** 上传售后问题图片 */
export function uploadAfterSaleImage(file) {
  const form = new FormData()
  form.append('file', file)
  return http.post('/customer/after-sale/image', form, {
    headers: { 'Content-Type': 'multipart/form-data' },
  })
}

/** 发起售后申请 */
export function createAfterSale(data) {
  return http.post('/customer/after-sale', data)
}

/** 我的售后列表 */
export function getAfterSaleList(params) {
  return http.get('/customer/after-sale/list', { params })
}

/** 我的售后详情 */
export function getAfterSaleDetail(id) {
  return http.get(`/customer/after-sale/${id}`)
}