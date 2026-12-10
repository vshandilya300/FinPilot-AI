const API_BASE_URL = import.meta.env.VITE_API_BASE_URL ?? "";

export interface LoginRequest { email: string; password: string }
export interface RegisterRequest { email: string; fullName: string; password: string }
export interface AuthTokenResponse { accessToken: string; tokenType: string; expiresInSeconds: number }
export interface UserResponse { id: string; email: string; fullName: string }
export interface WalletResponse { id: string; userId: string; currency: string; balanceMinor: number; version: number; createdAt: string }
export interface TransferHistoryItem {
  id: string;
  counterpartyWalletId: string;
  direction: "INCOMING" | "OUTGOING";
  amountMinor: number;
  currency: string;
  status: string;
  createdAt: string;
}
export interface CreateTransferRequest { destinationWalletId: string; amountMinor: number }
export interface TransferResponse {
  id: string;
  senderWalletId: string;
  recipientWalletId: string;
  amountMinor: number;
  currency: string;
  status: string;
  createdAt: string;
}
export interface TransactionItem {
  id: string; direction: "INCOMING" | "OUTGOING"; amount: number; currency: string;
  status: string; createdAt: string; counterpartyLabel: string; categoryId: string | null;
  categoryName: string | null; reversed: boolean;
}
export interface TransactionPage { items: TransactionItem[]; nextCursor: string | null; hasMore: boolean; limit: number; sort: string }
export interface AnalyticsSummary { currency: string; currentBalance: number; sent: number; received: number; funded: number; withdrawn: number; netFlow: number; transferCount: number; categorizedSpending: number }
export interface CashflowPoint { date: string; inflow: number; outflow: number; netFlow: number; balance: number }
export interface Cashflow { currency: string; bucket: string; points: CashflowPoint[] }
export interface BalanceHistory { currency: string; bucket: string; points: Array<{ date: string; balance: number }> }
export interface TransactionVolume { currency: string; bucket: string; points: Array<{ date: string; incoming: number; outgoing: number; funding: number; withdrawal: number }> }
export interface PaymentOperation { id: string; kind: string; amountMinor: number; currency: string; status: string; createdAt: string; updatedAt: string }
export interface WalletFunds { walletId: string; currency: string; postedBalanceMinor: number; reservedMinor: number; availableMinor: number }
export interface SavingsGoal { id: string; name: string; targetMinor: number; allocatedMinor: number; availableMinor: number; currency: string; status: string; createdAt: string; targetDate: string | null }
export interface CategoryBreakdown { currency: string; month: string; categories: Array<{ id: string; name: string; kind: string; color: string; system: boolean; spending: number; previousMonthSpending: number }> }
export interface Budget { id: string; categoryId: string; categoryName: string; color: string; month: string; amountLimit: number; spent: number; remaining: number; percentUsed: number; currency: string; status: string }
export interface Insight { id: string; kind: string; title: string; message: string; severity: string; amount: number | null; currency: string }
export interface TransactionDetail extends TransactionItem { ledgerImpact: number; reversalTransferId: string | null }
export interface TransactionFilters { cursor?: string; status?: string; direction?: string; search?: string; from?: string; to?: string; minAmount?: string; maxAmount?: string; sort?: string }
export interface SavedRecipient { id: string; recipientWalletId: string; alias: string; createdAt: string }
export interface NotificationItem { id: string; title: string; message: string; transferId: string | null; createdAt: string; readAt: string | null }
export interface NotificationList { items: NotificationItem[]; unreadCount: number }
export interface KnowledgeCitation { reference: string; documentId: string; chunkId: string; title: string; sourceUrl: string; chunkIndex: number }
export interface AiChatResponse { answer: string; disclaimer: string; citations: KnowledgeCitation[] }

export class ApiError extends Error {
  readonly status: number;
  readonly fieldErrors: Array<{ field: string; message: string }>;

  constructor(message: string, status: number, fieldErrors: Array<{ field: string; message: string }> = []) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.fieldErrors = fieldErrors;
  }
}

interface ProblemResponse { title?: string; detail?: string; errors?: Array<{ field: string; message: string }> }

async function request<T>(path: string, init: RequestInit = {}, token?: string): Promise<T> {
  const headers = new Headers(init.headers);
  if (init.body) headers.set("Content-Type", "application/json");
  if (token) headers.set("Authorization", `Bearer ${token}`);
  const response = await fetch(`${API_BASE_URL}${path}`, { ...init, headers });
  if (!response.ok) {
    const problem = (await response.json().catch(() => ({}))) as ProblemResponse;
    throw new ApiError(problem.detail ?? problem.title ?? "The request could not be completed.", response.status, problem.errors ?? []);
  }
  if (response.status === 204) return undefined as T;
  return (await response.json()) as T;
}

export const api = {
  login: (credentials: LoginRequest) => request<AuthTokenResponse>("/api/auth/login", { method: "POST", body: JSON.stringify(credentials) }),
  register: (details: RegisterRequest) => request<UserResponse>("/api/auth/register", { method: "POST", body: JSON.stringify(details) }),
  chat: (token: string, message: string) => request<AiChatResponse>("/api/ai/chat", {
    method: "POST", body: JSON.stringify({ message }), signal: AbortSignal.timeout(180_000),
  }, token),
  getWallet: (token: string) => request<WalletResponse>("/api/wallet", {}, token),
  createWallet: (token: string, currency: string) => request<WalletResponse>("/api/wallet", { method: "POST", body: JSON.stringify({ currency }) }, token),
  getRecentTransfers: (token: string) => request<TransferHistoryItem[]>("/api/transfers", {}, token),
  getTransactions: (token: string, options: TransactionFilters = {}) => {
    const query = new URLSearchParams({ limit: "20", sort: "NEWEST" });
    for (const [key, value] of Object.entries(options)) if (value) query.set(key, value);
    return request<TransactionPage>(`/api/v1/transactions?${query.toString()}`, {}, token);
  },
  getTransaction: (token: string, id: string) => request<TransactionDetail>(`/api/v1/transactions/${id}`, {}, token),
  downloadReceipt: async (token: string, id: string) => {
    const response = await fetch(`${API_BASE_URL}/api/v1/transactions/${id}/receipt`, { headers: { Authorization: `Bearer ${token}` } });
    if (!response.ok) throw new ApiError("Could not download the demo receipt.", response.status);
    return response.text();
  },
  exportTransactions: async (token: string, filters: Omit<TransactionFilters, "cursor"> = {}) => {
    const query = new URLSearchParams();
    for (const [key, value] of Object.entries(filters)) if (value) query.set(key, value);
    const response = await fetch(`${API_BASE_URL}/api/v1/transactions/export?${query.toString()}`, { headers: { Authorization: `Bearer ${token}` } });
    if (!response.ok) throw new ApiError("Could not export transaction history.", response.status);
    return response.text();
  },
  getAnalytics: (token: string, from: string, to: string) => request<AnalyticsSummary>(`/api/v1/analytics/summary?${new URLSearchParams({ from, to })}`, {}, token),
  getCashflow: (token: string, from: string, to: string, bucket = "day") => request<Cashflow>(`/api/v1/analytics/cashflow?${new URLSearchParams({ from, to, bucket })}`, {}, token),
  getBalanceHistory: (token: string, from: string, to: string, bucket = "day") => request<BalanceHistory>(`/api/v1/analytics/balance-history?${new URLSearchParams({ from, to, bucket })}`, {}, token),
  getVolume: (token: string, from: string, to: string, bucket = "day") => request<TransactionVolume>(`/api/v1/analytics/volume?${new URLSearchParams({ from, to, bucket })}`, {}, token),
  getBudgets: (token: string, month?: string) => request<Budget[]>(`/api/v1/budgets${month ? `?month=${encodeURIComponent(month)}` : ""}`, {}, token),
  getCategories: (token: string, month?: string) => request<CategoryBreakdown>(`/api/v1/categories${month ? `?month=${encodeURIComponent(month)}` : ""}`, {}, token),
  createCategory: (token: string, name: string, kind: "EXPENSE" | "INCOME", color: string) => request<CategoryBreakdown["categories"][number]>("/api/v1/categories", { method: "POST", body: JSON.stringify({ name, kind, color }) }, token),
  assignCategory: (token: string, transactionId: string, categoryId: string) => request<void>(`/api/v1/transactions/${transactionId}/category/${categoryId}`, { method: "PUT" }, token),
  clearCategory: (token: string, transactionId: string) => request<void>(`/api/v1/transactions/${transactionId}/category`, { method: "DELETE" }, token),
  saveBudget: (token: string, categoryId: string, month: string, amountLimit: number) => request<Budget[]>("/api/v1/budgets", { method: "PUT", body: JSON.stringify({ categoryId, month, amountLimit }) }, token),
  deleteBudget: (token: string, categoryId: string, month: string) => request<Budget[]>(`/api/v1/budgets?${new URLSearchParams({ categoryId, month })}`, { method: "DELETE" }, token),
  getInsights: (token: string) => request<Insight[]>("/api/v1/insights", {}, token),
  getNotifications: (token: string) => request<NotificationList>("/api/v1/notifications", {}, token),
  markNotificationsRead: (token: string) => request<void>("/api/v1/notifications/read", { method: "POST" }, token),
  getSavingsGoals: (token: string) => request<SavingsGoal[]>("/api/v1/goals", {}, token),
  createSavingsGoal: (token: string, name: string, targetMinor: number, currency: string, targetDate?: string) => request<SavingsGoal>("/api/v1/goals", { method: "POST", body: JSON.stringify({ name, targetMinor, currency, targetDate: targetDate || null }) }, token),
  contributeToGoal: (token: string, id: string, amountMinor: number, key: string) => request<SavingsGoal>(`/api/v1/goals/${id}/contributions`, { method: "POST", headers: { "Idempotency-Key": key }, body: JSON.stringify({ amountMinor }) }, token),
  releaseFromGoal: (token: string, id: string, amountMinor: number, key: string) => request<SavingsGoal>(`/api/v1/goals/${id}/releases`, { method: "POST", headers: { "Idempotency-Key": key }, body: JSON.stringify({ amountMinor }) }, token),
  requestFunding: (token: string, amountMinor: number, currency: string, idempotencyKey: string) =>
    request<PaymentOperation>("/api/v1/funding-requests", { method: "POST", headers: { "Idempotency-Key": idempotencyKey }, body: JSON.stringify({ amountMinor, currency }) }, token),
  getFunding: (token: string, id: string) => request<PaymentOperation>(`/api/v1/funding-requests/${id}`, {}, token),
  requestWithdrawal: (token: string, amountMinor: number, currency: string, idempotencyKey: string) =>
    request<PaymentOperation>("/api/v1/withdrawal-requests", { method: "POST", headers: { "Idempotency-Key": idempotencyKey }, body: JSON.stringify({ amountMinor, currency }) }, token),
  getPaymentOperation: (token: string, id: string) => request<PaymentOperation>(`/api/v1/payment-operations/${id}`, {}, token),
  cancelWithdrawal: (token: string, id: string) => request<PaymentOperation>(`/api/v1/withdrawal-requests/${id}/cancel`, { method: "POST" }, token),
  getWalletFunds: (token: string) => request<WalletFunds>("/api/v1/wallet-funds", {}, token),
  getSavedRecipients: (token: string) => request<SavedRecipient[]>("/api/v1/recipients", {}, token),
  saveRecipient: (token: string, recipientWalletId: string, alias: string) => request<SavedRecipient>("/api/v1/recipients", { method: "POST", body: JSON.stringify({ recipientWalletId, alias }) }, token),
  deleteRecipient: (token: string, id: string) => request<void>(`/api/v1/recipients/${id}`, { method: "DELETE" }, token),
  createTransfer: (token: string, details: CreateTransferRequest, idempotencyKey: string) =>
    request<TransferResponse>("/api/transfers", {
      method: "POST",
      headers: { "Idempotency-Key": idempotencyKey },
      body: JSON.stringify(details),
    }, token),
};
