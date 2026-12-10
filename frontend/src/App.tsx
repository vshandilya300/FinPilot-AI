import { useCallback, useEffect, useRef, useState, type FormEvent, type ReactNode } from "react";
import { Link, Navigate, Route, Routes, useLocation, useNavigate } from "react-router";
import { ApiError, api, type AiChatResponse } from "./api/client";
import { useAuth } from "./auth/AuthContext";
import { RequireAuth } from "./auth/RequireAuth";
import "./App.css";

function Brand({ light = false }: { light?: boolean }) {
  return <Link to="/" className={`inline-flex items-center gap-3 no-underline ${light ? "text-white" : "text-[#173d2d]"}`}>
    <span className="grid size-10 place-items-center rounded-xl bg-[#174a37] text-white"><svg aria-hidden="true" viewBox="0 0 24 24" className="size-5" fill="none" stroke="currentColor" strokeWidth="1.8"><path strokeLinecap="round" strokeLinejoin="round" d="M4 7.5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H6a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h12M4 9h14m-1 5h3m-3 0a1.5 1.5 0 1 0 0 .01" /></svg></span>
    <span className="text-lg font-semibold tracking-tight">FinPilot</span>
  </Link>;
}

function AuthLayout({ children }: { children: ReactNode }) {
  return <main className="relative flex min-h-screen items-center justify-center overflow-hidden bg-[#0b1211] px-5 py-12 text-[#e8efea]">
    <div className="auth-grid pointer-events-none absolute inset-0" />
    <div className="auth-glow pointer-events-none absolute -top-40 left-1/2 h-[520px] w-[700px] -translate-x-1/2" />
    <div className="relative z-10 w-full max-w-[440px]">
      <div className="mb-10 text-center"><div className="mb-8 flex justify-center"><Brand light /></div>
        <p className="mb-3 text-xs font-semibold uppercase tracking-[0.24em] text-emerald-300">Your money, in focus</p>
        <h1 className="text-3xl font-semibold tracking-tight text-white">A calmer way to manage money.</h1>
        <p className="mt-3 text-sm leading-6 text-[#9aa9a1]">A clear view of your finances starts here.</p>
      </div>
      {children}
      <p className="mt-8 text-center text-xs text-[#74827b]">FinPilot uses simulated balances for this demo.</p>
    </div>
  </main>;
}

function Field({ label, type = "text", name, autoComplete, required = true }: { label: string; type?: string; name: string; autoComplete?: string; required?: boolean }) {
  return <label className="block space-y-2 text-sm font-medium text-[#d8e1dc]">
    <span>{label}</span>
    <input name={name} type={type} autoComplete={autoComplete} required={required}
      className="w-full rounded-xl border border-white/10 bg-[#101a17] px-4 py-3 text-white outline-none transition placeholder:text-[#64726b] focus:border-emerald-300/70 focus:ring-4 focus:ring-emerald-300/10" />
  </label>;
}

function FormError({ message }: { message: string }) {
  return <div role="alert" className="rounded-xl border border-rose-400/20 bg-rose-400/10 px-4 py-3 text-sm text-rose-200">{message}</div>;
}

function LoginPage() {
  const { login, isAuthenticated } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const notice = (location.state as { notice?: string } | null)?.notice;
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  if (isAuthenticated) return <Navigate to="/dashboard" replace />;

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError(""); setBusy(true);
    const data = new FormData(event.currentTarget);
    try {
      await login({ email: String(data.get("email")), password: String(data.get("password")) });
      const from = (location.state as { from?: { pathname?: string } } | null)?.from?.pathname;
      navigate(from ?? "/dashboard", { replace: true });
    } catch (cause) { setError(cause instanceof Error ? cause.message : "Unable to sign in."); }
    finally { setBusy(false); }
  }

  return <AuthLayout><section className="rounded-2xl border border-white/10 bg-[#111b18]/90 p-7 shadow-2xl shadow-black/30 sm:p-8">
    <div className="mb-6"><h2 className="text-xl font-semibold text-white">Welcome back</h2><p className="mt-1 text-sm text-[#91a097]">Sign in to continue to your workspace.</p></div>
    <form className="space-y-5" onSubmit={submit}>
      {notice && <div role="status" className="rounded-xl border border-emerald-300/20 bg-emerald-300/10 px-4 py-3 text-sm text-emerald-100">{notice}</div>}
      {error && <FormError message={error} />}
      <Field label="Email address" name="email" type="email" autoComplete="email" />
      <Field label="Password" name="password" type="password" autoComplete="current-password" />
      <button disabled={busy} className="w-full rounded-xl bg-emerald-300 px-4 py-3 font-semibold text-emerald-950 transition hover:bg-emerald-200 disabled:cursor-wait disabled:opacity-60">{busy ? "Signing in…" : "Sign in"}</button>
    </form>
    <p className="mt-6 text-center text-sm text-[#91a097]">New to FinPilot? <Link className="font-medium text-emerald-300 hover:text-emerald-200" to="/register">Create an account</Link></p>
  </section></AuthLayout>;
}

function RegisterPage() {
  const navigate = useNavigate();
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError(""); setBusy(true);
    const data = new FormData(event.currentTarget);
    try {
      await api.register({ email: String(data.get("email")), fullName: String(data.get("fullName")), password: String(data.get("password")) });
      navigate("/login", { replace: true, state: { notice: "Account created. Sign in to continue." } });
    } catch (cause) {
      setError(cause instanceof ApiError ? `${cause.message}${cause.fieldErrors.length ? ` ${cause.fieldErrors.map((item) => `${item.field}: ${item.message}`).join("; ")}` : ""}` : "Unable to create your account.");
    } finally { setBusy(false); }
  }
  return <AuthLayout><section className="rounded-2xl border border-white/10 bg-[#111b18]/90 p-7 shadow-2xl shadow-black/30 sm:p-8">
    <div className="mb-6"><h2 className="text-xl font-semibold text-white">Create your account</h2><p className="mt-1 text-sm text-[#91a097]">Start with a personal view of your finances.</p></div>
    <form className="space-y-4" onSubmit={submit}>
      {error && <FormError message={error} />}
      <Field label="Full name" name="fullName" autoComplete="name" />
      <Field label="Email address" name="email" type="email" autoComplete="email" />
      <Field label="Password · at least 12 characters" name="password" type="password" autoComplete="new-password" />
      <button disabled={busy} className="mt-2 w-full rounded-xl bg-emerald-300 px-4 py-3 font-semibold text-emerald-950 transition hover:bg-emerald-200 disabled:cursor-wait disabled:opacity-60">{busy ? "Creating account…" : "Create account"}</button>
    </form>
    <p className="mt-6 text-center text-sm text-[#91a097]">Already have an account? <Link className="font-medium text-emerald-300 hover:text-emerald-200" to="/login">Sign in</Link></p>
  </section></AuthLayout>;
}

type DashboardSection = "overview" | "analytics" | "transactions" | "wallet" | "budgets" | "goals" | "copilot";
const dashboardNavigation: Array<{ id: DashboardSection; label: string; path: string }> = [
  { id: "overview", label: "Overview", path: "/dashboard" },
  { id: "analytics", label: "Analytics", path: "/analytics" },
  { id: "transactions", label: "Transactions", path: "/transactions" },
  { id: "wallet", label: "Wallet", path: "/wallet" },
  { id: "budgets", label: "Budgets", path: "/budgets" },
  { id: "goals", label: "Goals", path: "/goals" },
  { id: "copilot", label: "Copilot", path: "/copilot" },
];

function NavigationIcon({ section }: { section: DashboardSection }) {
  const common = { viewBox: "0 0 24 24", className: "size-6", fill: "none", stroke: "currentColor", strokeWidth: 1.8, strokeLinecap: "round" as const, strokeLinejoin: "round" as const, "aria-hidden": true as const };
  if (section === "overview") return <svg {...common}><rect x="3.5" y="3.5" width="7" height="7" rx="1.5" /><rect x="13.5" y="3.5" width="7" height="7" rx="1.5" /><rect x="3.5" y="13.5" width="7" height="7" rx="1.5" /><rect x="13.5" y="13.5" width="7" height="7" rx="1.5" /></svg>;
  if (section === "analytics") return <svg {...common}><path d="M4 19V5M4 19h16M7 15l4-4 3 2 6-7" /><path d="M16 6h4v4" /></svg>;
  if (section === "transactions") return <svg {...common}><path d="M4 8h15l-3-3m4 11H5l3 3" /></svg>;
  if (section === "wallet") return <svg {...common}><path d="M4 6.5h14a2 2 0 0 1 2 2v9a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2V6a2 2 0 0 1 2-2h13" /><path d="M3.5 9h16.5m-4 4h4" /><circle cx="16" cy="13" r=".4" fill="currentColor" /></svg>;
  if (section === "budgets") return <svg {...common}><path d="M5 9a3 3 0 0 1 3-3h7a4 4 0 0 1 4 4v6a3 3 0 0 1-3 3H8a3 3 0 0 1-3-3v-1H4a2 2 0 0 1 0-4h1V9Z" /><path d="M19 11h1.5a1.5 1.5 0 0 1 0 3H19M9 9h.01M14 9h.01M11.5 13c.7.8 1.8.8 2.5 0" /></svg>;
  if (section === "goals") return <svg {...common}><circle cx="12" cy="12" r="9" /><circle cx="12" cy="12" r="5.5" /><circle cx="12" cy="12" r="2" /></svg>;
  return <svg {...common}><path d="M20 11.5a7.5 7.5 0 0 1-7.5 7.5H6l-2 2v-6.5A7.5 7.5 0 1 1 20 11.5Z" /><path d="M8 11.5h.01M12 11.5h.01M16 11.5h.01" /></svg>;
}

function DashboardPage({ section = "overview" }: { section?: DashboardSection }) {
  const { token, logout } = useAuth();
  const navigate = useNavigate();
  const [todayISO] = useState(() => new Date().toISOString().slice(0, 10));
  const [wallet, setWallet] = useState<Awaited<ReturnType<typeof api.getWallet>> | null>(null);
  const [transfers, setTransfers] = useState<Awaited<ReturnType<typeof api.getTransactions>> | null>(null);
  const [analytics, setAnalytics] = useState<Awaited<ReturnType<typeof api.getAnalytics>> | null>(null);
  const [cashflow, setCashflow] = useState<Awaited<ReturnType<typeof api.getCashflow>> | null>(null);
  const [balanceHistory, setBalanceHistory] = useState<Awaited<ReturnType<typeof api.getBalanceHistory>> | null>(null);
  const [volume, setVolume] = useState<Awaited<ReturnType<typeof api.getVolume>> | null>(null);
  const [analyticsPeriod, setAnalyticsPeriod] = useState("30d");
  const [customFrom, setCustomFrom] = useState(() => new Date(Date.now() - 29 * 86_400_000).toISOString().slice(0, 10));
  const [customTo, setCustomTo] = useState(() => new Date().toISOString().slice(0, 10));
  const [chartMode, setChartMode] = useState<"cashflow" | "balance" | "volume">("cashflow");
  const [budgets, setBudgets] = useState<Awaited<ReturnType<typeof api.getBudgets>>>([]);
  const [categoryBreakdown, setCategoryBreakdown] = useState<Awaited<ReturnType<typeof api.getCategories>> | null>(null);
  const [goals, setGoals] = useState<Awaited<ReturnType<typeof api.getSavingsGoals>>>([]);
  const [managementMonth, setManagementMonth] = useState(() => new Date().toISOString().slice(0, 7));
  const [goalName, setGoalName] = useState("");
  const [goalTarget, setGoalTarget] = useState("");
  const [goalTargetDate, setGoalTargetDate] = useState("");
  const [goalAmounts, setGoalAmounts] = useState<Record<string, string>>({});
  const [goalError, setGoalError] = useState("");
  const [goalBusy, setGoalBusy] = useState(false);
  const [categoryName, setCategoryName] = useState("");
  const [categoryKind, setCategoryKind] = useState<"EXPENSE" | "INCOME">("EXPENSE");
  const [budgetCategory, setBudgetCategory] = useState("");
  const [budgetLimit, setBudgetLimit] = useState("");
  const [managementError, setManagementError] = useState("");
  const [managementBusy, setManagementBusy] = useState(false);
  const goalRequestKeys = useRef<Record<string, { amountMinor: number; key: string }>>({});
  const [insights, setInsights] = useState<Awaited<ReturnType<typeof api.getInsights>>>([]);
  const [pageCursors, setPageCursors] = useState<Array<string | undefined>>([undefined]);
  const [pageIndex, setPageIndex] = useState(0);
  const [historyStatus, setHistoryStatus] = useState("");
  const [historySearch, setHistorySearch] = useState("");
  const [historyDirection, setHistoryDirection] = useState("");
  const [historyFrom, setHistoryFrom] = useState("");
  const [historyTo, setHistoryTo] = useState("");
  const [historyMinAmount, setHistoryMinAmount] = useState("");
  const [historyMaxAmount, setHistoryMaxAmount] = useState("");
  const [selectedTransaction, setSelectedTransaction] = useState<Awaited<ReturnType<typeof api.getTransaction>> | null>(null);
  const [detailError, setDetailError] = useState("");
  const [loading, setLoading] = useState(true);
  const [historyLoading, setHistoryLoading] = useState(false);
  const [walletMissing, setWalletMissing] = useState(false);
  const [error, setError] = useState("");
  const [historyError, setHistoryError] = useState("");
  const [creating, setCreating] = useState(false);
  const [addingMoney, setAddingMoney] = useState(false);
  const [withdrawingMoney, setWithdrawingMoney] = useState(false);
  const [notifications, setNotifications] = useState<Awaited<ReturnType<typeof api.getNotifications>> | null>(null);
  const [notificationsOpen, setNotificationsOpen] = useState(false);
  const [profileOpen, setProfileOpen] = useState(false);
  const [walletFunds, setWalletFunds] = useState<Awaited<ReturnType<typeof api.getWalletFunds>> | null>(null);

  const loadDashboard = useCallback(async () => {
    if (!token) return;
    setLoading(true); setError(""); setHistoryError("");
    try {
      const currentWallet = await api.getWallet(token);
      setWallet(currentWallet); setWalletMissing(false); setHistoryLoading(true);
      try {
        setPageCursors([undefined]); setPageIndex(0);
        setTransfers(await api.getTransactions(token));
      }
      catch (cause) { setHistoryError(cause instanceof Error ? cause.message : "Recent activity could not be loaded."); }
      finally { setHistoryLoading(false); }
      const to = analyticsPeriod === "custom" ? new Date(`${customTo}T23:59:59.999Z`) : new Date();
      const from = analyticsPeriod === "custom" ? new Date(`${customFrom}T00:00:00.000Z`) : new Date(to);
      if (analyticsPeriod !== "custom") from.setUTCDate(from.getUTCDate() - Number(analyticsPeriod.slice(0, -1)) + 1);
      const fromISO = from.toISOString(); const toISO = to.toISOString();
      const [summaryResult, flowResult, balanceResult, volumeResult, budgetResult, categoryResult, insightResult, goalResult] = await Promise.allSettled([
        api.getAnalytics(token, fromISO, toISO),
        api.getCashflow(token, fromISO, toISO),
        api.getBalanceHistory(token, fromISO, toISO),
        api.getVolume(token, fromISO, toISO),
        api.getBudgets(token, managementMonth), api.getCategories(token, managementMonth), api.getInsights(token), api.getSavingsGoals(token),
      ]);
      if (summaryResult.status === "fulfilled") setAnalytics(summaryResult.value);
      if (flowResult.status === "fulfilled") setCashflow(flowResult.value);
      if (balanceResult.status === "fulfilled") setBalanceHistory(balanceResult.value);
      if (volumeResult.status === "fulfilled") setVolume(volumeResult.value);
      if (budgetResult.status === "fulfilled") setBudgets(budgetResult.value);
      if (categoryResult.status === "fulfilled") setCategoryBreakdown(categoryResult.value);
      if (insightResult.status === "fulfilled") setInsights(insightResult.value);
      if (goalResult.status === "fulfilled") setGoals(goalResult.value);
    } catch (cause) {
      if (cause instanceof ApiError && cause.status === 404) { setWallet(null); setWalletMissing(true); setTransfers(null); }
      else setError(cause instanceof Error ? cause.message : "Your account could not be loaded.");
    } finally { setLoading(false); }
  }, [token, analyticsPeriod, customFrom, customTo, managementMonth]);

  async function changeHistoryPage(nextIndex: number, cursor?: string) {
    if (!token) return;
    setHistoryLoading(true); setHistoryError("");
    try {
      const page = await api.getTransactions(token, { cursor, status: historyStatus, direction: historyDirection,
        search: historySearch, from: historyFrom ? new Date(`${historyFrom}T00:00:00.000Z`).toISOString() : undefined,
        to: historyTo ? new Date(`${historyTo}T23:59:59.999Z`).toISOString() : undefined,
        minAmount: historyMinAmount, maxAmount: historyMaxAmount });
      setTransfers(page); setPageIndex(nextIndex);
      setPageCursors((current) => current.slice(0, nextIndex + 1));
      if (page.hasMore && page.nextCursor) setPageCursors((current) => [...current.slice(0, nextIndex + 1), page.nextCursor!]);
    } catch (cause) { setHistoryError(cause instanceof Error ? cause.message : "Transaction history could not be loaded."); }
    finally { setHistoryLoading(false); }
  }

  async function showTransaction(id: string) {
    if (!token) return;
    setDetailError(""); setSelectedTransaction(null);
    try { setSelectedTransaction(await api.getTransaction(token, id)); }
    catch (cause) { setDetailError(cause instanceof Error ? cause.message : "Transaction details could not be loaded."); }
  }

  async function exportHistory() {
    if (!token) return;
    try {
      const csv = await api.exportTransactions(token, { status: historyStatus, direction: historyDirection, search: historySearch,
        from: historyFrom ? new Date(`${historyFrom}T00:00:00.000Z`).toISOString() : undefined,
        to: historyTo ? new Date(`${historyTo}T23:59:59.999Z`).toISOString() : undefined,
        minAmount: historyMinAmount, maxAmount: historyMaxAmount });
      const url = URL.createObjectURL(new Blob([csv], { type: "text/csv;charset=utf-8" }));
      const link = document.createElement("a"); link.href = url; link.download = "finpilot-transactions.csv";
      link.click(); URL.revokeObjectURL(url);
    } catch (cause) { setHistoryError(cause instanceof Error ? cause.message : "Transaction history could not be exported."); }
  }

  async function downloadReceipt(id: string) {
    if (!token) return;
    try {
      const receipt = await api.downloadReceipt(token, id);
      const url = URL.createObjectURL(new Blob([receipt], { type: "text/plain;charset=utf-8" }));
      const link = document.createElement("a"); link.href = url; link.download = `finpilot-demo-receipt-${id}.txt`;
      link.click(); URL.revokeObjectURL(url);
    } catch (cause) { setDetailError(cause instanceof Error ? cause.message : "Could not download the demo receipt."); }
  }

  useEffect(() => { void loadDashboard(); }, [loadDashboard]);

  useEffect(() => {
    if (!token) return;
    void api.getNotifications(token).then(setNotifications).catch(() => setNotifications(null));
  }, [token]);

  useEffect(() => {
    if (section !== "wallet" || !token || walletMissing) return;
    void api.getWalletFunds(token).then(setWalletFunds).catch(() => setWalletFunds(null));
  }, [section, token, walletMissing, wallet?.balanceMinor]);

  async function createWallet() {
    if (!token) return;
    setCreating(true); setError("");
    try { await api.createWallet(token, "USD"); await loadDashboard(); }
    catch (cause) { setError(cause instanceof Error ? cause.message : "Your wallet could not be created."); }
    finally { setCreating(false); }
  }

  async function createGoal(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setGoalError("");
    if (!token || !wallet) return;
    const targetMinor = amountToMinor(goalTarget);
    if (!goalName.trim() || targetMinor === null) { setGoalError("Enter a goal name and a positive target amount."); return; }
    setGoalBusy(true);
    try {
      const created = await api.createSavingsGoal(token, goalName.trim(), targetMinor, wallet.currency, goalTargetDate || undefined);
      setGoals((current) => [created, ...current]); setGoalName(""); setGoalTarget(""); setGoalTargetDate("");
    } catch (cause) { setGoalError(cause instanceof Error ? cause.message : "Savings goal could not be created."); }
    finally { setGoalBusy(false); }
  }

  async function changeGoal(goalId: string, action: "contribute" | "release") {
    if (!token) return;
    setGoalError("");
    const amountMinor = amountToMinor(goalAmounts[goalId] ?? "");
    if (amountMinor === null) { setGoalError("Enter an amount greater than zero with up to two decimal places."); return; }
    const keyId = `${goalId}:${action}`;
    const previous = goalRequestKeys.current[keyId];
    const key = previous?.amountMinor === amountMinor ? previous.key : crypto.randomUUID();
    goalRequestKeys.current[keyId] = { amountMinor, key };
    setGoalBusy(true);
    try {
      const changed = action === "contribute"
        ? await api.contributeToGoal(token, goalId, amountMinor, key)
        : await api.releaseFromGoal(token, goalId, amountMinor, key);
      delete goalRequestKeys.current[keyId];
      setGoals((current) => current.map((goal) => goal.id === goalId ? changed : goal));
      setGoalAmounts((current) => ({ ...current, [goalId]: "" }));
      if (action === "release") setWallet(await api.getWallet(token));
    } catch (cause) { setGoalError(cause instanceof Error ? cause.message : "Savings goal could not be updated."); }
    finally { setGoalBusy(false); }
  }

  async function createCategory(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (!token || !categoryName.trim()) return;
    setManagementBusy(true); setManagementError("");
    try { await api.createCategory(token, categoryName.trim(), categoryKind, "#6B8F71"); setCategoryName(""); await loadDashboard(); }
    catch (cause) { setManagementError(cause instanceof Error ? cause.message : "Category could not be created."); }
    finally { setManagementBusy(false); }
  }

  async function saveBudget(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (!token || !budgetCategory) return;
    const amountLimit = Number(budgetLimit);
    if (!Number.isFinite(amountLimit) || amountLimit <= 0 || !/^\\d+(?:\\.\\d{1,2})?$/.test(budgetLimit.trim())) { setManagementError("Enter a positive budget with up to two decimal places."); return; }
    setManagementBusy(true); setManagementError("");
    try { setBudgets(await api.saveBudget(token, budgetCategory, managementMonth, amountLimit)); setBudgetLimit(""); }
    catch (cause) { setManagementError(cause instanceof Error ? cause.message : "Budget could not be saved."); }
    finally { setManagementBusy(false); }
  }

  async function removeBudget(categoryId: string) {
    if (!token || !window.confirm("Delete this budget for the selected month?")) return;
    setManagementBusy(true); setManagementError("");
    try { setBudgets(await api.deleteBudget(token, categoryId, managementMonth)); }
    catch (cause) { setManagementError(cause instanceof Error ? cause.message : "Budget could not be deleted."); }
    finally { setManagementBusy(false); }
  }

  async function tagTransaction(categoryId: string) {
    if (!token || !selectedTransaction) return;
    setDetailError("");
    try {
      if (categoryId) await api.assignCategory(token, selectedTransaction.id, categoryId);
      else await api.clearCategory(token, selectedTransaction.id);
      setSelectedTransaction(await api.getTransaction(token, selectedTransaction.id));
      const [page, categoryResult] = await Promise.all([api.getTransactions(token, { sort: "NEWEST", cursor: pageCursors[pageIndex] }), api.getCategories(token, managementMonth)]);
      setTransfers(page); setCategoryBreakdown(categoryResult);
      setBudgets(await api.getBudgets(token, managementMonth));
    } catch (cause) { setDetailError(cause instanceof Error ? cause.message : "Category could not be updated."); }
  }

  const signOut = () => { logout(); navigate("/login", { replace: true }); };
  const pageTitle = dashboardNavigation.find((item) => item.id === section)?.label ?? "Overview";
  async function openNotifications() {
    setNotificationsOpen((open) => !open);
    if (!notificationsOpen && token) {
      try {
        const latest = await api.getNotifications(token);
        setNotifications(latest);
        if (latest.unreadCount > 0) {
          await api.markNotificationsRead(token);
          setNotifications({ ...latest, unreadCount: 0, items: latest.items.map((item) => ({ ...item, readAt: item.readAt ?? new Date().toISOString() })) });
        }
      } catch { /* keep the dashboard usable if notifications are temporarily unavailable */ }
    }
  }
  const chartMax = cashflow?.points.reduce((max, point) => Math.max(max, point.inflow, point.outflow), 1) ?? 1;
  const balances = balanceHistory?.points ?? [];
  const balanceValues = balances.map((point) => point.balance);
  const balanceLow = Math.min(...balanceValues, 0);
  const balanceHigh = Math.max(...balanceValues, 1);
  const balancePolyline = balances.map((point, index) => `${balances.length < 2 ? 300 : index / (balances.length - 1) * 600},${140 - (point.balance - balanceLow) / Math.max(1, balanceHigh - balanceLow) * 120}`).join(" ");
  const volumeMax = Math.max(1, ...(volume?.points.map((point) => point.incoming + point.outgoing + point.funding + point.withdrawal) ?? []));
  const categorySpending = (categoryBreakdown?.categories ?? []).filter((category) => category.spending > 0);
  const categoryTotal = categorySpending.reduce((total, category) => total + category.spending, 0);
  const previousCategoryTotal = (categoryBreakdown?.categories ?? []).reduce((total, category) => total + category.previousMonthSpending, 0);
  let categoryAngle = 0;
  const categoryGradient = categoryTotal > 0
    ? `conic-gradient(${categorySpending.map((category) => { const start = categoryAngle; categoryAngle += category.spending / categoryTotal * 360; return `${category.color} ${start}deg ${categoryAngle}deg`; }).join(",")})`
    : "conic-gradient(#e8ede9 0deg 360deg)";
  const activeGoals = goals.filter((goal) => goal.allocatedMinor < goal.targetMinor);
  const completedGoals = goals.filter((goal) => goal.allocatedMinor >= goal.targetMinor);
  return <main className="min-h-screen bg-[#f4f6f3] text-[#18221d]">
    <header className="bg-[#f4f6f3] px-5 pt-5 sm:px-8">
      <div className="nav-shell mx-auto max-w-7xl rounded-[26px] border border-[#dce5de] bg-white px-4 py-4 text-[#18221d] shadow-[0_14px_38px_rgba(25,55,37,0.07)] sm:px-5 sm:py-5">
        <div className="flex items-center justify-between gap-4">
          <Brand />
          <div className="flex items-center gap-2">
            <span className="hidden rounded-full bg-[#eef4ef] px-3 py-1.5 text-xs font-medium text-[#607168] sm:inline-flex">Personal account</span>
            <Link to="/transfer" className="rounded-lg bg-[#1b553e] px-3 py-2 text-xs font-semibold text-white hover:bg-[#226b4d] sm:px-4 sm:text-sm">Send money</Link>
            <div className="relative">
              <button onClick={() => void openNotifications()} aria-label={`Notifications${notifications?.unreadCount ? `, ${notifications.unreadCount} unread` : ""}`} aria-expanded={notificationsOpen} className="relative grid size-10 place-items-center rounded-xl border border-[#dce5de] text-[#53645a] hover:bg-[#f5f8f5]"><svg aria-hidden="true" viewBox="0 0 24 24" className="size-5" fill="none" stroke="currentColor" strokeWidth="1.8"><path strokeLinecap="round" strokeLinejoin="round" d="M18 9a6 6 0 0 0-12 0c0 7-3 7-3 9h18c0-2-3-2-3-9M10 21h4" /></svg>{Boolean(notifications?.unreadCount) && <span className="absolute right-1 top-1 size-2 rounded-full bg-rose-500" />}</button>
              {notificationsOpen && <div className="absolute right-0 z-40 mt-2 w-[min(22rem,calc(100vw-2rem))] rounded-2xl border border-[#dce5de] bg-white p-4 text-[#18221d] shadow-xl"><div className="flex items-center justify-between"><h2 className="font-semibold">Notifications</h2><button onClick={() => setNotificationsOpen(false)} aria-label="Close notifications" className="rounded px-2 text-lg">×</button></div>{notifications?.items.length ? <ul className="mt-3 max-h-72 space-y-3 overflow-auto">{notifications.items.map((item) => <li key={item.id} className="border-t border-[#edf0ed] pt-3"><p className="text-sm font-semibold">{item.title}</p><p className="mt-1 text-xs leading-5 text-[#738078]">{item.message}</p><p className="mt-1 text-[11px] text-[#9aa49e]">{formatDate(item.createdAt, true)}</p></li>)}</ul> : <p className="py-6 text-center text-sm text-[#738078]">You’re all caught up.</p>}</div>}
            </div>
            <div className="relative">
              <button onClick={() => setProfileOpen((open) => !open)} aria-label="Open profile menu" aria-expanded={profileOpen} className="grid size-10 place-items-center rounded-xl bg-[#eaf3ec] text-sm font-bold text-[#276144]">FP</button>
              {profileOpen && <div className="absolute right-0 z-40 mt-2 w-40 rounded-xl border border-[#dce5de] bg-white p-2 text-[#18221d] shadow-xl"><p className="px-3 py-2 text-xs text-[#738078]">Personal account</p><button onClick={signOut} className="w-full rounded-lg px-3 py-2 text-left text-sm font-semibold text-[#425148] hover:bg-[#f5f7f5]">Sign out</button></div>}
            </div>
          </div>
        </div>
        <nav aria-label="Main navigation" className="app-nav mt-4 grid grid-cols-3 gap-2 border-t border-[#e8eee9] pt-4 text-center sm:mt-5 sm:gap-3 sm:pt-5 md:grid-cols-7">
          {dashboardNavigation.map((item) => <Link key={item.id} to={item.path} aria-current={section === item.id ? "page" : undefined} className={`flex min-h-[76px] flex-col items-center justify-center gap-2 rounded-2xl px-2 py-3 text-sm transition ${section === item.id ? "bg-[#eaf3ec] font-semibold text-[#173d2d]" : "text-[#66756c] hover:bg-[#f5f8f5] hover:text-[#18221d]"}`}><NavigationIcon section={item.id} /><span>{item.label}</span></Link>)}
        </nav>
      </div>
    </header>
    <div className="mx-auto max-w-7xl px-5 pb-16 pt-9 sm:px-8 sm:pt-12">
      <div className="mb-8 flex flex-wrap items-end justify-between gap-4">
        <div><p className="text-sm font-medium text-[#738078]">Personal account</p><h1 className="mt-1 text-3xl font-semibold tracking-tight text-[#16221b] sm:text-4xl">{pageTitle}</h1></div>
        <button onClick={() => void loadDashboard()} disabled={loading} className="rounded-lg border border-[#dce4dd] bg-white px-4 py-2.5 text-sm font-semibold text-[#3c4c42] shadow-sm hover:bg-[#f8faf8] disabled:opacity-50">Refresh</button>
      </div>

      {loading ? <DashboardSkeleton /> : error ? <section className="rounded-2xl border border-rose-200 bg-white p-8 shadow-sm"><p className="text-sm font-semibold text-rose-700">We couldn’t load your account</p><p className="mt-2 text-sm text-[#69776f]">{error}</p><button onClick={() => void loadDashboard()} className="mt-5 rounded-lg bg-[#173d2d] px-4 py-2.5 text-sm font-semibold text-white">Try again</button></section> : walletMissing ? <section className="rounded-2xl border border-[#dfe7e0] bg-white px-6 py-12 text-center shadow-sm sm:px-12"><div className="mx-auto grid size-14 place-items-center rounded-2xl bg-[#e9f4ed] text-2xl text-[#26734f]">＋</div><h2 className="mt-5 text-xl font-semibold">Create your wallet</h2><p className="mx-auto mt-2 max-w-md text-sm leading-6 text-[#738078]">Your wallet keeps your balance and transfer activity together. It starts at zero and uses USD.</p><button disabled={creating} onClick={() => void createWallet()} className="mt-6 rounded-xl bg-[#173d2d] px-5 py-3 text-sm font-semibold text-white hover:bg-[#20543d] disabled:opacity-60">{creating ? "Creating wallet…" : "Create USD wallet"}</button>{error && <p role="alert" className="mt-4 text-sm text-rose-700">{error}</p>}</section> : wallet ? <>
        {(section === "overview" || section === "wallet") && <section id="overview" className="grid gap-5 lg:grid-cols-[1.55fr_1fr]">
          <div className="relative overflow-hidden rounded-3xl bg-[#143b2b] p-7 text-white shadow-lg shadow-[#173d2d]/10 sm:p-9">
            <div className="balance-glow pointer-events-none absolute -right-20 -top-32 size-[380px] rounded-full" />
            <div className="relative flex h-full min-h-[225px] flex-col justify-between">
              <div className="flex items-start justify-between gap-4"><div><p className="text-sm font-medium text-[#b6d2c2]">Available balance</p><p className="mt-4 text-4xl font-semibold tracking-tight sm:text-5xl">{formatMoney(wallet.balanceMinor, wallet.currency)}</p></div><span className="rounded-full border border-white/15 bg-white/10 px-3 py-1.5 text-xs font-medium text-[#d7e8dd]">{wallet.currency} wallet</span></div>
              <div className="mt-10 flex flex-wrap items-end justify-between gap-4"><div><p className="text-xs uppercase tracking-[0.16em] text-[#a9c8b6]">Wallet ID</p><p className="mt-1 font-mono text-xs text-[#d2e3d8]">{wallet.id}</p></div><div className="flex items-center gap-3"><span className="flex items-center gap-2 text-sm text-[#c5dccd]"><span className="size-2 rounded-full bg-[#8de0ac]" />Active</span><button onClick={() => setAddingMoney(true)} className="rounded-lg bg-emerald-300 px-3 py-2 text-sm font-semibold text-emerald-950">Add demo money</button><button onClick={() => setWithdrawingMoney(true)} className="rounded-lg border border-white/25 px-3 py-2 text-sm font-semibold text-white">Withdraw</button></div></div>
            </div>
          </div>
          <div className="flex flex-col justify-between rounded-3xl border border-[#e0e7e1] bg-white p-7 shadow-sm sm:p-8">
            <div><p className="text-sm font-medium text-[#738078]">Your account</p><h2 className="mt-2 text-xl font-semibold tracking-tight">Ready when you are.</h2><p className="mt-3 max-w-sm text-sm leading-6 text-[#738078]">Your balance is updated from the wallet service. Recent transfers appear below as they complete.</p></div>
            <div className="mt-8 border-t border-[#edf0ed] pt-5"><p className="text-xs font-medium uppercase tracking-[0.13em] text-[#87928b]">Wallet opened</p><p className="mt-1 text-sm font-medium text-[#3e4b43]">{formatDate(wallet.createdAt)}</p></div>
          </div>
        </section>}

        {section === "wallet" && <section aria-label="Wallet details" className="mt-6 grid gap-5 lg:grid-cols-3">
          <article className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm"><p className="text-sm text-[#738078]">Available to spend</p><p className="mt-2 text-2xl font-semibold">{formatMoney(walletFunds?.availableMinor ?? wallet.balanceMinor, wallet.currency)}</p><p className="mt-2 text-xs text-[#87928b]">Posted wallet balance minus active withdrawal holds.</p></article>
          <article className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm"><p className="text-sm text-[#738078]">Pending withdrawal holds</p><p className="mt-2 text-2xl font-semibold">{formatMoney(walletFunds?.reservedMinor ?? 0, wallet.currency)}</p><p className="mt-2 text-xs text-[#87928b]">Reserved until the simulated payout completes or is cancelled.</p></article>
          <article className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm"><p className="text-sm font-semibold">Demo wallet limits</p><p className="mt-2 text-sm leading-6 text-[#738078]">Add money is capped at $1,000,000 per request. Withdrawals can use available funds only. No bank or payment gateway is connected.</p></article>
        </section>}

        {analytics && (section === "overview" || section === "analytics" || section === "budgets") && <section aria-label={section === "budgets" ? "Budget management and spending analysis" : "Financial analytics"} className="mt-6 grid gap-5 lg:grid-cols-[1.4fr_1fr]">
          <div className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm sm:p-7">
            <div className="flex flex-wrap items-start justify-between gap-3"><div><h2 className="text-lg font-semibold tracking-tight">Financial analytics</h2><p className="mt-1 text-sm text-[#738078]">Completed ledger activity · {analyticsPeriod === "custom" ? `${customFrom} to ${customTo}` : `last ${analyticsPeriod}`}</p></div><div className="flex flex-wrap gap-2"><label className="sr-only" htmlFor="analytics-period">Analytics period</label><select id="analytics-period" value={analyticsPeriod} onChange={(event) => setAnalyticsPeriod(event.target.value)} className="rounded-lg border border-[#dce4dd] bg-white px-3 py-2 text-sm"><option value="7d">7 days</option><option value="30d">30 days</option><option value="90d">90 days</option><option value="custom">Custom</option></select><label className="sr-only" htmlFor="analytics-chart">Chart type</label><select id="analytics-chart" value={chartMode} onChange={(event) => setChartMode(event.target.value as typeof chartMode)} className="rounded-lg border border-[#dce4dd] bg-white px-3 py-2 text-sm"><option value="cashflow">Cashflow</option><option value="balance">Balance</option><option value="volume">Volume</option></select></div></div>
            {analyticsPeriod === "custom" && <div className="mt-3 flex flex-wrap gap-3"><label className="text-xs text-[#738078]">From <input type="date" value={customFrom} max={customTo} onChange={(event) => setCustomFrom(event.target.value)} className="ml-2 rounded-lg border border-[#dce4dd] px-2 py-1.5 text-sm text-[#18221d]" /></label><label className="text-xs text-[#738078]">To <input type="date" value={customTo} min={customFrom} onChange={(event) => setCustomTo(event.target.value)} className="ml-2 rounded-lg border border-[#dce4dd] px-2 py-1.5 text-sm text-[#18221d]" /></label></div>}
            <div className="mt-5 grid grid-cols-2 gap-3 sm:grid-cols-5"><Metric label="Current balance" value={formatMajorMoney(analytics.currentBalance, analytics.currency)} /><Metric label="Sent" value={formatMajorMoney(analytics.sent, analytics.currency)} /><Metric label="Received" value={formatMajorMoney(analytics.received, analytics.currency)} /><Metric label="Demo funding" value={formatMajorMoney(analytics.funded, analytics.currency)} /><Metric label="Withdrawn" value={formatMajorMoney(analytics.withdrawn, analytics.currency)} /></div>
            {chartMode === "cashflow" && <div className="mt-7 flex h-36 items-end gap-1 border-b border-[#e8ede9] px-1" role="img" aria-label="Cashflow bars from completed ledger entries">
              {(cashflow?.points ?? []).map((point) => <div key={point.date} title={`${point.date}: incoming ${point.inflow.toFixed(2)}, outgoing ${point.outflow.toFixed(2)}`} className="flex h-full min-w-0 flex-1 items-end justify-center gap-px"><span className="w-1/2 rounded-t bg-[#7cb28c]" style={{ height: `${Math.max(2, point.inflow / chartMax * 100)}%` }} /><span className="w-1/2 rounded-t bg-[#d7dfd8]" style={{ height: `${Math.max(2, point.outflow / chartMax * 100)}%` }} /></div>)}
            </div>}
            {chartMode === "balance" && (balances.length ? <svg className="mt-7 h-36 w-full overflow-visible border-b border-[#e8ede9]" viewBox="0 0 600 150" role="img" aria-label="Running wallet balance from posted ledger entries" preserveAspectRatio="none"><polyline points={balancePolyline} fill="none" stroke="#45845d" strokeWidth="3" strokeLinejoin="round" strokeLinecap="round" />{balances.map((point, index) => <circle key={point.date} cx={balances.length < 2 ? 300 : index / (balances.length - 1) * 600} cy={140 - (point.balance - balanceLow) / Math.max(1, balanceHigh - balanceLow) * 120} r="2.5" fill="#245a3a"><title>{`${point.date}: ${formatMajorMoney(point.balance, analytics.currency)}`}</title></circle>)}</svg> : <p className="mt-7 grid h-36 place-items-center rounded-xl bg-[#f6f8f6] text-sm text-[#738078]">No posted balance activity in this period.</p>)}
            {chartMode === "volume" && <div className="mt-7 flex h-36 items-end gap-1 border-b border-[#e8ede9] px-1" role="img" aria-label="Daily transaction volume by type">{(volume?.points ?? []).map((point) => { const total = point.incoming + point.outgoing + point.funding + point.withdrawal; return <div key={point.date} title={`${point.date}: ${total} transactions`} className="flex h-full min-w-0 flex-1 items-end justify-center gap-px">{[[point.incoming, "#7cb28c"], [point.outgoing, "#d7dfd8"], [point.funding, "#639ad1"], [point.withdrawal, "#d69c68"]].map(([count, color], index) => <span key={index} className="w-1/4 rounded-t" style={{ height: `${Math.max(2, Number(count) / volumeMax * 100)}%`, backgroundColor: String(color) }} />)}</div>; })}</div>}
            {chartMode === "cashflow" && <div className="mt-3 flex flex-wrap gap-4 text-xs text-[#738078]"><span><i className="mr-1 inline-block size-2 rounded-sm bg-[#7cb28c]" />Inflow</span><span><i className="mr-1 inline-block size-2 rounded-sm bg-[#d7dfd8]" />Outflow</span><span className="ml-auto">Net movement {formatMajorMoney(analytics.netFlow, analytics.currency)}</span></div>}
            {chartMode === "volume" && <div className="mt-3 flex flex-wrap gap-3 text-xs text-[#738078]"><span>Incoming</span><span>Outgoing</span><span>Funding</span><span>Withdrawal</span><span className="ml-auto">{analytics.transferCount} transactions</span></div>}
            {chartMode === "balance" && <div className="mt-3 flex justify-between text-xs text-[#738078]"><span>{balances[0]?.date ?? ""}</span><span>Posted ledger balance</span><span>{balances.at(-1)?.date ?? ""}</span></div>}
            <p className="mt-2 text-right text-xs text-[#738078]">Categorized spend {formatMajorMoney(analytics.categorizedSpending, analytics.currency)}</p>
          </div>
          <div className="space-y-5">
            <div className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm sm:p-7"><div className="flex items-center justify-between gap-2"><h2 className="text-lg font-semibold tracking-tight">Monthly budgets</h2><label className="sr-only" htmlFor="management-month">Budget month</label><input id="management-month" type="month" value={managementMonth} onChange={(event) => setManagementMonth(event.target.value)} className="rounded-lg border border-[#dce4dd] px-2 py-1 text-xs" /></div><p className="mt-1 text-sm text-[#738078]">Progress for {managementMonth}</p>{budgets.length ? <div className="mt-5 space-y-4">{budgets.map((budget) => <div key={budget.id}><div className="flex items-center justify-between gap-3 text-sm"><span className="font-medium">{budget.categoryName}</span><span className="text-[#738078]">{formatMajorMoney(budget.spent, budget.currency)} / {formatMajorMoney(budget.amountLimit, budget.currency)}</span></div><div className="mt-2 h-2 overflow-hidden rounded-full bg-[#edf1ee]"><div className={`h-full rounded-full ${budget.status === "EXCEEDED" ? "bg-rose-500" : budget.status === "NEAR_LIMIT" ? "bg-amber-400" : "bg-[#6da67c]"}`} style={{ width: `${Math.min(100, budget.percentUsed)}%` }} /></div><div className="mt-1 flex justify-between text-[11px] text-[#87928b]"><span>{budget.status === "EXCEEDED" ? "Over budget" : budget.status === "NEAR_LIMIT" ? "Approaching limit" : "On track"} · {Math.round(budget.percentUsed)}% used</span><button disabled={managementBusy} onClick={() => void removeBudget(budget.categoryId)} className="font-semibold text-[#6b766f] hover:text-rose-700 disabled:opacity-50">Delete</button></div></div>)}</div> : <p className="mt-5 rounded-xl bg-[#f6f8f6] p-4 text-sm text-[#738078]">No category budgets are set for this month yet.</p>}
              <form onSubmit={(event) => void saveBudget(event)} className="mt-5 flex flex-wrap gap-2"><label className="sr-only" htmlFor="budget-category">Budget category</label><select id="budget-category" value={budgetCategory} onChange={(event) => setBudgetCategory(event.target.value)} className="min-w-0 flex-1 rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"><option value="">Expense category</option>{(categoryBreakdown?.categories ?? []).filter((category) => category.kind === "EXPENSE").map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}</select><label className="sr-only" htmlFor="budget-limit">Monthly budget limit</label><input id="budget-limit" inputMode="decimal" value={budgetLimit} onChange={(event) => setBudgetLimit(event.target.value)} placeholder="Limit" className="w-24 rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"/><button disabled={managementBusy || !budgetCategory} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm font-semibold disabled:opacity-50">Save budget</button></form>
            </div>
            <div className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm sm:p-7"><h2 className="text-lg font-semibold tracking-tight">Spending by category</h2><p className="mt-1 text-sm text-[#738078]">Completed categorized transfers · {managementMonth}</p><div className="mt-4 grid grid-cols-2 gap-3"><Metric label="This month" value={formatMajorMoney(categoryTotal, wallet.currency)} /><Metric label="Previous month" value={formatMajorMoney(previousCategoryTotal, wallet.currency)} /></div>{categoryTotal > 0 ? <div className="mt-5 flex items-center gap-5"><div className="grid size-28 shrink-0 place-items-center rounded-full" style={{ background: categoryGradient }} role="img" aria-label="Spending share by category"><div className="grid size-16 place-items-center rounded-full bg-white text-center text-[10px] leading-3 text-[#738078]"><span>total<br />{formatMajorMoney(categoryTotal, wallet.currency)}</span></div></div><ul className="min-w-0 space-y-2">{categorySpending.slice(0, 5).map((category) => <li key={category.id} className="flex items-center gap-2 text-xs"><i className="size-2 shrink-0 rounded-full" style={{ backgroundColor: category.color }} /><span className="min-w-0 truncate">{category.name}</span><span className="ml-auto font-medium">{formatMajorMoney(category.spending, wallet.currency)}</span></li>)}</ul></div> : <p className="mt-5 rounded-xl bg-[#f6f8f6] p-4 text-sm text-[#738078]">Tag completed wallet outflows to see this chart. Funding is not counted as income.</p>}</div>
            <div className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm sm:p-7"><h2 className="text-lg font-semibold tracking-tight">Spending insights</h2>{insights.length ? <ul className="mt-4 space-y-3">{insights.slice(0, 4).map((insight) => <li key={insight.id} className="border-l-2 border-[#9dbca5] pl-3"><p className="text-sm font-semibold">{insight.title}</p><p className="mt-1 text-xs leading-5 text-[#738078]">{insight.message}</p></li>)}</ul> : <p className="mt-3 text-sm text-[#738078]">Insights will appear as transfers are categorized.</p>}</div>
          </div>
          <section aria-label="Manage spending categories" className="mt-5 rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm sm:p-7"><h2 className="text-lg font-semibold tracking-tight">Spending categories</h2><p className="mt-1 text-sm text-[#738078]">Create categories and tag completed transactions from their receipt.</p><form onSubmit={(event) => void createCategory(event)} className="mt-4 flex flex-wrap gap-2"><label className="sr-only" htmlFor="category-name">New category name</label><input id="category-name" maxLength={80} value={categoryName} onChange={(event) => setCategoryName(event.target.value)} placeholder="Category name" className="min-w-0 flex-1 rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"/><label className="sr-only" htmlFor="category-kind">Category type</label><select id="category-kind" value={categoryKind} onChange={(event) => setCategoryKind(event.target.value as "EXPENSE" | "INCOME")} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"><option value="EXPENSE">Expense</option><option value="INCOME">Income</option></select><button disabled={managementBusy} className="rounded-lg bg-[#173d2d] px-4 py-2 text-sm font-semibold text-white disabled:opacity-50">Add category</button></form>{managementError && <p role="alert" className="mt-3 text-sm text-rose-700">{managementError}</p>}</section>
        </section>}

        {(section === "overview" || section === "goals") && <section aria-label="Savings goals" className="mt-6 rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm sm:p-7">
          <div><h2 className="text-lg font-semibold tracking-tight">Savings goals</h2><p className="mt-1 text-sm text-[#738078]">Earmarked within your wallet. Goal allocations reserve existing funds and never add to your balance.</p></div>
          <form onSubmit={(event) => void createGoal(event)} className="mt-5 grid gap-3 sm:grid-cols-[1fr_180px_180px_auto]">
            <label className="sr-only" htmlFor="goal-name">Goal name</label><input id="goal-name" value={goalName} onChange={(event) => setGoalName(event.target.value)} maxLength={80} placeholder="Goal name" className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm" />
            <label className="sr-only" htmlFor="goal-target">Target amount</label><input id="goal-target" inputMode="decimal" value={goalTarget} onChange={(event) => setGoalTarget(event.target.value)} placeholder={`Target (${wallet.currency})`} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm" />
            <label className="sr-only" htmlFor="goal-date">Target date</label><input id="goal-date" type="date" min={todayISO} value={goalTargetDate} onChange={(event) => setGoalTargetDate(event.target.value)} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm text-[#738078]" />
            <button disabled={goalBusy} className="rounded-lg bg-[#173d2d] px-4 py-2 text-sm font-semibold text-white disabled:opacity-60">Create goal</button>
          </form>
          {goalError && <p role="alert" className="mt-3 text-sm text-rose-700">{goalError}</p>}
          {goals.length ? <><div className="mt-6 grid gap-4 md:grid-cols-2">{activeGoals.map((goal) => { const percent = Math.min(100, goal.allocatedMinor / goal.targetMinor * 100); return <article key={goal.id} className="rounded-2xl border border-[#e8ede9] p-4"><div className="flex items-center justify-between gap-3"><div><h3 className="font-semibold">{goal.name}</h3>{goal.targetDate && <p className="mt-1 text-xs text-[#738078]">Target {goal.targetDate}</p>}</div><span className="text-xs text-[#738078]">{percent.toFixed(0)}%</span></div><div className="mt-3 flex justify-between text-sm"><span>{formatMoney(goal.allocatedMinor, goal.currency)}</span><span className="text-[#738078]">of {formatMoney(goal.targetMinor, goal.currency)}</span></div><div className="mt-2 h-2 overflow-hidden rounded-full bg-[#edf1ee]"><div className="h-full rounded-full bg-[#6da67c]" style={{ width: `${percent}%` }} /></div><div className="mt-4 flex gap-2"><label className="sr-only" htmlFor={`goal-amount-${goal.id}`}>Goal allocation amount</label><input id={`goal-amount-${goal.id}`} inputMode="decimal" value={goalAmounts[goal.id] ?? ""} onChange={(event) => setGoalAmounts((current) => ({ ...current, [goal.id]: event.target.value }))} placeholder={wallet.currency} className="min-w-0 flex-1 rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"/><button disabled={goalBusy} onClick={() => void changeGoal(goal.id, "contribute")} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm font-semibold">Allocate</button><button disabled={goalBusy || goal.allocatedMinor === 0} onClick={() => void changeGoal(goal.id, "release")} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm font-semibold disabled:opacity-40">Release</button></div></article>; })}</div>{completedGoals.length > 0 && <div className="mt-7"><h3 className="text-sm font-semibold text-[#536158]">Completed goals</h3><div className="mt-3 grid gap-3 sm:grid-cols-2">{completedGoals.map((goal) => <article key={goal.id} className="rounded-xl border border-[#e8ede9] bg-[#f7faf7] p-4"><div className="flex items-center justify-between"><div><p className="font-semibold">{goal.name}</p><p className="mt-1 text-xs text-[#738078]">Target reached{goal.targetDate ? ` · due ${goal.targetDate}` : ""}</p></div><span className="rounded-full bg-[#e4f2e8] px-3 py-1 text-xs font-semibold text-[#276144]">Complete</span></div><div className="mt-3 flex gap-2"><label className="sr-only" htmlFor={`goal-release-${goal.id}`}>Amount to release</label><input id={`goal-release-${goal.id}`} inputMode="decimal" value={goalAmounts[goal.id] ?? ""} onChange={(event) => setGoalAmounts((current) => ({ ...current, [goal.id]: event.target.value }))} placeholder="Release amount" className="min-w-0 flex-1 rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"/><button disabled={goalBusy} onClick={() => void changeGoal(goal.id, "release")} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm font-semibold">Release to wallet</button></div></article>)}</div></div>}</> : <p className="mt-5 rounded-xl bg-[#f6f8f6] p-4 text-sm text-[#738078]">No savings goals yet. Create one, then allocate funds from your available wallet balance.</p>}
        </section>}

        {(section === "overview" || section === "transactions") && <section id="activity" className="mt-9 overflow-hidden rounded-3xl border border-[#e0e7e1] bg-white shadow-sm">
          <div className="border-b border-[#edf0ed] px-6 py-5 sm:px-8"><div className="flex flex-wrap items-center justify-between gap-4"><div><h2 className="text-lg font-semibold tracking-tight">Transaction history</h2><p className="mt-1 text-sm text-[#738078]">Search, filter, and page through your transfers</p></div><div className="flex flex-wrap gap-2"><label className="sr-only" htmlFor="history-search">Search transactions</label><input id="history-search" value={historySearch} onChange={(event) => setHistorySearch(event.target.value)} onKeyDown={(event) => { if (event.key === "Enter") void changeHistoryPage(0); }} placeholder="Search transactions" className="w-44 rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"/><label className="sr-only" htmlFor="history-status">Filter by status</label><select id="history-status" value={historyStatus} onChange={(event) => setHistoryStatus(event.target.value)} className="rounded-lg border border-[#dce4dd] bg-white px-3 py-2 text-sm"><option value="">All statuses</option><option value="COMPLETED">Completed</option><option value="PENDING">Pending</option><option value="FAILED">Failed</option></select><label className="sr-only" htmlFor="history-direction">Filter by direction</label><select id="history-direction" value={historyDirection} onChange={(event) => setHistoryDirection(event.target.value)} className="rounded-lg border border-[#dce4dd] bg-white px-3 py-2 text-sm"><option value="">All types</option><option value="INCOMING">Incoming</option><option value="OUTGOING">Outgoing</option></select><button onClick={() => void changeHistoryPage(0)} className="rounded-lg bg-[#173d2d] px-3 py-2 text-sm font-semibold text-white">Apply</button><button onClick={() => void exportHistory()} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm font-semibold">Export CSV</button></div></div><div className="mt-3 flex flex-wrap gap-2"><label className="text-xs text-[#738078]">From <input type="date" value={historyFrom} onChange={(event) => setHistoryFrom(event.target.value)} className="ml-1 rounded-lg border border-[#dce4dd] px-2 py-1 text-sm text-[#18221d]" /></label><label className="text-xs text-[#738078]">To <input type="date" value={historyTo} onChange={(event) => setHistoryTo(event.target.value)} className="ml-1 rounded-lg border border-[#dce4dd] px-2 py-1 text-sm text-[#18221d]" /></label><label className="text-xs text-[#738078]">Min <input inputMode="decimal" value={historyMinAmount} onChange={(event) => setHistoryMinAmount(event.target.value)} className="ml-1 w-20 rounded-lg border border-[#dce4dd] px-2 py-1 text-sm text-[#18221d]" /></label><label className="text-xs text-[#738078]">Max <input inputMode="decimal" value={historyMaxAmount} onChange={(event) => setHistoryMaxAmount(event.target.value)} className="ml-1 w-20 rounded-lg border border-[#dce4dd] px-2 py-1 text-sm text-[#18221d]" /></label></div></div>
          {historyLoading ? <ActivitySkeleton /> : historyError ? <div className="px-6 py-10 text-center sm:px-8"><p className="text-sm text-rose-700">{historyError}</p><button onClick={() => void changeHistoryPage(pageIndex, pageCursors[pageIndex])} className="mt-3 text-sm font-semibold text-[#26734f]">Try again</button></div> : !transfers || transfers.items.length === 0 ? <div className="px-6 py-14 text-center sm:px-8"><div className="mx-auto grid size-12 place-items-center rounded-2xl bg-[#f0f4f1] text-xl text-[#718078]">↗</div><h3 className="mt-4 text-sm font-semibold">No transfers found</h3><p className="mt-1 text-sm text-[#87928b]">Try changing your search or filters.</p></div> : <><div className="divide-y divide-[#edf0ed]">{transfers.items.map((transfer) => <TransferRow key={transfer.id} transfer={transfer} onSelect={() => void showTransaction(transfer.id)} />)}</div><div className="flex items-center justify-between border-t border-[#edf0ed] px-6 py-4 sm:px-8"><span className="text-xs text-[#738078]">Page {pageIndex + 1} · {transfers.items.length} transactions</span><div className="flex gap-2"><button disabled={pageIndex === 0 || historyLoading} onClick={() => void changeHistoryPage(pageIndex - 1, pageCursors[pageIndex - 1])} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm disabled:opacity-40">Previous</button><button disabled={!transfers.hasMore || historyLoading} onClick={() => void changeHistoryPage(pageIndex + 1, transfers.nextCursor ?? undefined)} className="rounded-lg border border-[#dce4dd] px-3 py-2 text-sm disabled:opacity-40">Next</button></div></div></>}
        </section>}
        {detailError && <p role="alert" className="mt-3 text-sm text-rose-700">{detailError}</p>}
        {selectedTransaction && <div className="fixed inset-0 z-50 grid place-items-center bg-black/40 p-4" role="presentation" onClick={() => setSelectedTransaction(null)}><section role="dialog" aria-modal="true" aria-labelledby="transaction-detail-title" onClick={(event) => event.stopPropagation()} className="w-full max-w-lg rounded-2xl bg-white p-6 shadow-2xl"><div className="flex justify-between"><div><p className="text-xs uppercase tracking-wide text-[#738078]">SIMULATED / NOT A BANK RECEIPT</p><h2 id="transaction-detail-title" className="mt-1 text-xl font-semibold">{selectedTransaction.direction === "INCOMING" ? "Money received" : "Money sent"}</h2></div><button onClick={() => setSelectedTransaction(null)} aria-label="Close receipt" className="rounded-lg px-3 py-1 text-lg">×</button></div><dl className="mt-5 space-y-3 text-sm"><div className="flex justify-between gap-3"><dt className="text-[#738078]">Reference</dt><dd className="font-mono text-xs">{selectedTransaction.id}</dd></div><div className="flex justify-between gap-3"><dt className="text-[#738078]">Amount</dt><dd className="font-semibold">{formatMajorMoney(selectedTransaction.amount, selectedTransaction.currency)}</dd></div><div className="flex justify-between gap-3"><dt className="text-[#738078]">Status</dt><dd>{selectedTransaction.status}</dd></div><div className="flex justify-between gap-3"><dt className="text-[#738078]">Date</dt><dd>{formatDate(selectedTransaction.createdAt, true)}</dd></div><div className="flex justify-between gap-3"><dt className="text-[#738078]">Counterparty</dt><dd>{selectedTransaction.counterpartyLabel}</dd></div><div className="flex justify-between gap-3"><dt className="text-[#738078]">Ledger impact</dt><dd>{formatMajorMoney(selectedTransaction.ledgerImpact, selectedTransaction.currency)}</dd></div>{selectedTransaction.categoryName && <div className="flex justify-between gap-3"><dt className="text-[#738078]">Category</dt><dd>{selectedTransaction.categoryName}</dd></div>}</dl><label className="mt-4 block text-xs font-medium text-[#738078]" htmlFor="transaction-category">Spending category</label><select id="transaction-category" value={selectedTransaction.categoryId ?? ""} onChange={(event) => void tagTransaction(event.target.value)} className="mt-1 w-full rounded-lg border border-[#dce4dd] px-3 py-2 text-sm"><option value="">No category</option>{(categoryBreakdown?.categories ?? []).filter((category) => selectedTransaction.direction === "OUTGOING" ? ["EXPENSE", "TRANSFER"].includes(category.kind) : ["INCOME", "TRANSFER"].includes(category.kind)).map((category) => <option key={category.id} value={category.id}>{category.name}</option>)}</select>{detailError && <p role="alert" className="mt-3 text-sm text-rose-700">{detailError}</p>}<div className="mt-6 flex flex-wrap gap-2"><button onClick={() => void downloadReceipt(selectedTransaction.id)} className="rounded-lg bg-[#173d2d] px-4 py-2.5 text-sm font-semibold text-white">Download demo receipt</button><button onClick={() => window.print()} className="rounded-lg border border-[#dce4dd] px-4 py-2.5 text-sm font-semibold">Print receipt</button></div></section></div>}
        {addingMoney && token && <AddMoneyDialog token={token} currency={wallet.currency} onClose={() => setAddingMoney(false)} onCompleted={() => { setAddingMoney(false); void loadDashboard(); }} />}
        {withdrawingMoney && token && <WithdrawMoneyDialog token={token} onClose={() => setWithdrawingMoney(false)} onCompleted={() => { setWithdrawingMoney(false); void loadDashboard(); }} />}
      </> : null}
    </div>
  </main>;
}

function AddMoneyDialog({ token, currency, onClose, onCompleted }: { token: string; currency: string; onClose: () => void; onCompleted: () => void }) {
  const [amount, setAmount] = useState("");
  const [operation, setOperation] = useState<Awaited<ReturnType<typeof api.requestFunding>> | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const idempotencyKey = useRef("");
  const onCompletedRef = useRef(onCompleted);
  onCompletedRef.current = onCompleted;

  useEffect(() => {
    if (!operation || operation.status === "POSTED" || operation.status === "FAILED") return;
    let active = true;
    let timer = 0;
    const poll = () => {
      void api.getFunding(token, operation.id).then((next) => {
        if (!active) return;
        setOperation(next);
        if (next.status === "POSTED") onCompletedRef.current();
        else if (next.status !== "FAILED") timer = window.setTimeout(poll, 1200);
      }).catch((cause: unknown) => { if (active) setError(cause instanceof Error ? cause.message : "Could not check funding status."); });
    };
    timer = window.setTimeout(poll, 1200);
    return () => { active = false; window.clearTimeout(timer); };
  }, [operation?.id, token]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError("");
    const match = /^(\d+)(?:\.(\d{1,2}))?$/.exec(amount.trim());
    if (!match) { setError("Enter an amount with up to two decimal places."); return; }
    const amountMinor = Number(match[1]) * 100 + Number((match[2] ?? "").padEnd(2, "0"));
    if (!Number.isSafeInteger(amountMinor) || amountMinor <= 0 || amountMinor > 100_000_000) { setError("Enter a positive amount up to 1,000,000."); return; }
    if (!idempotencyKey.current) idempotencyKey.current = crypto.randomUUID();
    setBusy(true);
    try { setOperation(await api.requestFunding(token, amountMinor, currency, idempotencyKey.current)); }
    catch (cause) { setError(cause instanceof Error ? cause.message : "The funding request could not be submitted."); }
    finally { setBusy(false); }
  }

  return <div className="fixed inset-0 z-50 grid place-items-center bg-black/40 p-4" role="presentation" onClick={onClose}>
    <section role="dialog" aria-modal="true" aria-labelledby="add-money-title" onClick={(event) => event.stopPropagation()} className="w-full max-w-md rounded-2xl bg-white p-6 shadow-2xl">
      <div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-wide text-emerald-700">Demo / simulated</p><h2 id="add-money-title" className="mt-1 text-xl font-semibold">Add money</h2></div><button onClick={onClose} aria-label="Close" className="rounded-lg px-3 py-1 text-lg">×</button></div>
      <p className="mt-2 text-sm text-[#738078]">No bank or payment service is connected. A simulated provider will report the result.</p>
      {operation ? <div className="mt-5 rounded-xl bg-[#f4f7f4] p-4" role="status"><p className="text-sm font-semibold">{operation.status === "PENDING" ? "Simulation pending" : operation.status === "POSTED" ? "Demo funds added" : "Simulation failed"}</p><p className="mt-1 text-sm text-[#738078]">{formatMoney(operation.amountMinor, operation.currency)} · {operation.status}</p>{operation.status === "FAILED" && <p className="mt-2 text-sm text-rose-700">No balance change was made.</p>}</div> : <form onSubmit={(event) => void submit(event)} className="mt-5 space-y-4"><label className="block space-y-2 text-sm font-medium"><span>Amount ({currency})</span><input autoFocus inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} placeholder="100.00" className="w-full rounded-xl border border-[#dce4dd] px-4 py-3 outline-none focus:border-[#4b8e68]" /></label>{error && <p role="alert" className="text-sm text-rose-700">{error}</p>}<button disabled={busy} className="w-full rounded-xl bg-[#173d2d] px-4 py-3 font-semibold text-white disabled:opacity-60">{busy ? "Submitting…" : "Request simulated funding"}</button></form>}
      {operation?.status === "FAILED" && <p role="alert" className="mt-3 text-sm text-rose-700">No funds were credited. You can close this dialog and retry with a new request.</p>}
    </section>
  </div>;
}

function WithdrawMoneyDialog({ token, onClose, onCompleted }: { token: string; onClose: () => void; onCompleted: () => void }) {
  const [funds, setFunds] = useState<Awaited<ReturnType<typeof api.getWalletFunds>> | null>(null);
  const [amount, setAmount] = useState("");
  const [operation, setOperation] = useState<Awaited<ReturnType<typeof api.requestWithdrawal>> | null>(null);
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const onCompletedRef = useRef(onCompleted);
  onCompletedRef.current = onCompleted;

  useEffect(() => { void api.getWalletFunds(token).then(setFunds).catch((cause: unknown) => setError(cause instanceof Error ? cause.message : "Could not load available funds.")); }, [token]);
  useEffect(() => {
    if (!operation || operation.status !== "HELD") return;
    let active = true; let timer = 0;
    const poll = () => void api.getPaymentOperation(token, operation.id).then((next) => {
      if (!active) return;
      setOperation(next);
      if (next.status === "SETTLED") onCompletedRef.current();
      else if (next.status === "HELD") timer = window.setTimeout(poll, 1200);
      else void api.getWalletFunds(token).then(setFunds);
    }).catch((cause: unknown) => { if (active) setError(cause instanceof Error ? cause.message : "Could not check withdrawal status."); });
    timer = window.setTimeout(poll, 1200);
    return () => { active = false; window.clearTimeout(timer); };
  }, [operation?.id, operation?.status, token]);

  async function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError("");
    if (!funds) return;
    const match = /^(\d+)(?:\.(\d{1,2}))?$/.exec(amount.trim());
    if (!match) { setError("Enter an amount with up to two decimal places."); return; }
    const amountMinor = Number(match[1]) * 100 + Number((match[2] ?? "").padEnd(2, "0"));
    if (!Number.isSafeInteger(amountMinor) || amountMinor <= 0 || amountMinor > funds.availableMinor) { setError("Amount must be positive and within available funds."); return; }
    setBusy(true);
    try { setOperation(await api.requestWithdrawal(token, amountMinor, funds.currency, crypto.randomUUID())); }
    catch (cause) { setError(cause instanceof Error ? cause.message : "The withdrawal could not be submitted."); }
    finally { setBusy(false); }
  }

  async function cancel() {
    if (!operation) return;
    setBusy(true);
    try { setOperation(await api.cancelWithdrawal(token, operation.id)); setFunds(await api.getWalletFunds(token)); }
    catch (cause) { setError(cause instanceof Error ? cause.message : "The withdrawal could not be cancelled."); }
    finally { setBusy(false); }
  }

  return <div className="fixed inset-0 z-50 grid place-items-center bg-black/40 p-4" role="presentation" onClick={onClose}>
    <section role="dialog" aria-modal="true" aria-labelledby="withdraw-title" onClick={(event) => event.stopPropagation()} className="w-full max-w-md rounded-2xl bg-white p-6 shadow-2xl">
      <div className="flex items-start justify-between"><div><p className="text-xs font-semibold uppercase tracking-wide text-emerald-700">Demo / simulated</p><h2 id="withdraw-title" className="mt-1 text-xl font-semibold">Withdraw money</h2></div><button onClick={onClose} aria-label="Close" className="rounded-lg px-3 py-1 text-lg">×</button></div>
      <p className="mt-2 text-sm text-[#738078]">No bank details are collected. Funds are reserved while the simulated payout is pending.</p>
      {funds && <div className="mt-4 grid grid-cols-2 gap-3 text-sm"><div className="rounded-xl bg-[#f4f7f4] p-3"><span className="text-[#738078]">Available</span><p className="mt-1 font-semibold">{formatMoney(funds.availableMinor, funds.currency)}</p></div><div className="rounded-xl bg-[#f4f7f4] p-3"><span className="text-[#738078]">Reserved</span><p className="mt-1 font-semibold">{formatMoney(funds.reservedMinor, funds.currency)}</p></div></div>}
      {operation ? <div className="mt-4 rounded-xl border border-[#e3e9e4] p-4" role="status"><p className="font-semibold">Withdrawal status: {operation.status}</p><ol className="mt-3 space-y-1 text-sm text-[#738078]"><li>✓ Request recorded</li><li>{operation.status === "SETTLED" ? "✓" : operation.status === "HELD" || operation.status === "PENDING_REVIEW" ? "•" : "✓"} Funds {operation.status === "SETTLED" ? "settled" : operation.status === "FAILED" || operation.status === "CANCELLED" ? "released" : "reserved"}</li><li>{operation.status === "SETTLED" ? "✓" : operation.status === "FAILED" || operation.status === "CANCELLED" ? "—" : "•"} Simulated payout {operation.status === "SETTLED" ? "complete" : operation.status}</li></ol>{operation.status === "PENDING_REVIEW" && <p className="mt-3 text-sm text-amber-800">Result is uncertain. The hold remains in place until you cancel it or a result arrives.</p>}{(operation.status === "HELD" || operation.status === "PENDING_REVIEW") && <button disabled={busy} onClick={() => void cancel()} className="mt-4 rounded-lg border border-[#dce4dd] px-3 py-2 text-sm font-semibold">Cancel and release hold</button>}{operation.status === "FAILED" && <p className="mt-2 text-sm text-rose-700">Payout failed; the reserved funds were released.</p>}</div> : <form onSubmit={(event) => void submit(event)} className="mt-4 space-y-4"><label className="block space-y-2 text-sm font-medium"><span>Amount ({funds?.currency ?? "…"})</span><input inputMode="decimal" value={amount} onChange={(event) => setAmount(event.target.value)} placeholder="25.00" className="w-full rounded-xl border border-[#dce4dd] px-4 py-3 outline-none focus:border-[#4b8e68]" /></label><button disabled={busy || !funds} className="w-full rounded-xl bg-[#173d2d] px-4 py-3 font-semibold text-white disabled:opacity-60">{busy ? "Submitting…" : "Request simulated withdrawal"}</button></form>}
      {error && <p role="alert" className="mt-3 text-sm text-rose-700">{error}</p>}
    </section>
  </div>;
}

interface TransferAttempt {
  destinationWalletId: string;
  amountMinor: number;
  idempotencyKey: string;
}

type CopilotMessage = { id: string; role: "user" | "assistant"; text: string; citations?: AiChatResponse["citations"] };

const copilotPrompts = [
  "How much did I spend this month?",
  "Break down my spending by category.",
  "Show my recent transfers.",
  "What is my current balance?",
  "Am I on track with my budgets this month?",
  "What is a good way to start an emergency fund?",
];

function CopilotPage() {
  const { token } = useAuth();
  const [messages, setMessages] = useState<CopilotMessage[]>([]);
  const [draft, setDraft] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");
  const bottomRef = useRef<HTMLDivElement>(null);

  useEffect(() => { bottomRef.current?.scrollIntoView({ behavior: "smooth", block: "end" }); }, [messages, busy]);

  async function sendMessage(message: string) {
    const value = message.trim();
    if (!token || !value || busy) return;
    setError(""); setBusy(true); setDraft("");
    setMessages((current) => [...current, { id: crypto.randomUUID(), role: "user", text: value }]);
    try {
      const response = await api.chat(token, value);
      setMessages((current) => [...current, {
        id: crypto.randomUUID(), role: "assistant", text: response.answer, citations: response.citations ?? [],
      }]);
    } catch (cause) {
      setDraft(value);
      setError(cause instanceof DOMException && cause.name === "TimeoutError"
        ? "Copilot is taking longer than expected. Please try again."
        : cause instanceof Error ? cause.message : "Copilot could not answer right now. Please try again.");
    } finally { setBusy(false); }
  }

  function submit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    void sendMessage(draft);
  }

  return <main className="min-h-screen bg-[#f4f6f3] text-[#18221d]">
    <header className="bg-[#f4f6f3] px-5 pt-5 sm:px-8">
      <div className="nav-shell mx-auto max-w-7xl rounded-[26px] border border-[#dce5de] bg-white px-4 py-4 shadow-[0_14px_38px_rgba(25,55,37,0.07)] sm:px-5 sm:py-5">
        <div className="flex items-center justify-between gap-4"><Brand /><span className="rounded-full bg-[#eef4ef] px-3 py-1.5 text-xs font-medium text-[#607168]">Personal account</span></div>
        <nav aria-label="Main navigation" className="app-nav mt-4 grid grid-cols-3 gap-2 border-t border-[#e8eee9] pt-4 text-center sm:mt-5 sm:gap-3 sm:pt-5 md:grid-cols-7">
          {dashboardNavigation.map((item) => <Link key={item.id} to={item.path} aria-current={item.id === "copilot" ? "page" : undefined} className={`flex min-h-[68px] flex-col items-center justify-center gap-2 rounded-2xl px-2 py-2 text-xs transition sm:text-sm ${item.id === "copilot" ? "bg-[#eaf3ec] font-semibold text-[#173d2d]" : "text-[#66756c] hover:bg-[#f5f8f5] hover:text-[#18221d]"}`}><NavigationIcon section={item.id} /><span>{item.label}</span></Link>)}
        </nav>
      </div>
    </header>

    <div className="mx-auto max-w-5xl px-5 pb-12 pt-8 sm:px-8 sm:pt-10">
      <div className="mb-6 flex flex-wrap items-end justify-between gap-4">
        <div><p className="text-sm font-medium text-[#738078]">Your financial guide</p><h1 className="mt-1 text-3xl font-semibold tracking-tight text-[#16221b] sm:text-4xl">FinPilot Copilot</h1><p className="mt-2 max-w-2xl text-sm leading-6 text-[#738078]">Ask general money questions or get a concise view of your categorized spending and recent transfers.</p></div>
        {messages.length > 0 && <button type="button" onClick={() => { setMessages([]); setError(""); }} className="rounded-xl border border-[#dce4dd] bg-white px-4 py-2.5 text-sm font-semibold text-[#46564c] hover:bg-[#f8faf8]">New conversation</button>}
      </div>

      <section aria-label="Copilot conversation" className="overflow-hidden rounded-3xl border border-[#dfe7e0] bg-white shadow-sm">
        <div className="flex items-center gap-3 border-b border-[#edf0ed] px-5 py-4 sm:px-7">
          <div className="grid size-10 place-items-center rounded-2xl bg-[#eaf3ec] text-[#276144]"><NavigationIcon section="copilot" /></div>
          <div><h2 className="text-sm font-semibold">Money, made clearer</h2><p className="mt-0.5 text-xs text-[#839087]">Grounded answers with sources where available</p></div>
          <span className="ml-auto flex items-center gap-2 text-xs text-[#6c7b71]"><span className="size-2 rounded-full bg-[#58a574]" />Private session</span>
        </div>

        <div className="copilot-scroll h-[min(58vh,560px)] min-h-[360px] overflow-y-auto px-4 py-5 sm:px-7 sm:py-7" role="log" aria-live="polite" aria-relevant="additions text" aria-label="Conversation messages">
          {messages.length === 0 ? <div className="mx-auto flex min-h-[310px] max-w-2xl flex-col justify-center">
            <div className="mx-auto grid size-14 place-items-center rounded-2xl bg-[#eaf3ec] text-[#276144]"><NavigationIcon section="copilot" /></div>
            <h3 className="mt-5 text-center text-xl font-semibold tracking-tight">What would you like to understand?</h3>
            <p className="mx-auto mt-2 max-w-lg text-center text-sm leading-6 text-[#758178]">Copilot can explain general financial topics, summarize this month's categorized spending, compare categories, or show your latest transfers.</p>
            <div className="mt-6 grid gap-2 sm:grid-cols-2">
              {copilotPrompts.map((prompt) => <button key={prompt} type="button" onClick={() => void sendMessage(prompt)} disabled={busy} className="group rounded-2xl border border-[#e5ebe6] bg-[#fbfcfb] px-4 py-3 text-left text-sm leading-5 text-[#47564d] transition hover:border-[#b9d2c1] hover:bg-[#f3f8f4] disabled:opacity-50"><span>{prompt}</span><span aria-hidden="true" className="float-right pl-2 text-[#6b9a79] transition group-hover:translate-x-1">→</span></button>)}
            </div>
          </div> : <div className="mx-auto max-w-2xl space-y-5">
            {messages.map((message) => <div key={message.id} className={`flex ${message.role === "user" ? "justify-end" : "justify-start"}`}>
              <div className={`max-w-[92%] rounded-2xl px-4 py-3.5 sm:max-w-[85%] sm:px-5 ${message.role === "user" ? "rounded-br-md bg-[#173d2d] text-white" : "rounded-bl-md bg-[#f3f6f3] text-[#29372f]"}`}>
                <p className="whitespace-pre-wrap text-sm leading-6">{message.text}</p>
                {message.citations && message.citations.length > 0 && <div className="mt-4 border-t border-[#dfe7e0] pt-3"><p className="text-[11px] font-semibold uppercase tracking-[0.12em] text-[#6d7d72]">Sources</p><ul className="mt-2 space-y-2">{message.citations.map((citation) => {
                  const sourceUrl = safeCitationUrl(citation.sourceUrl);
                  return <li key={citation.chunkId} className="flex gap-2 text-xs leading-5 text-[#65746a]"><span className="shrink-0 rounded-md bg-white px-1.5 py-0.5 font-semibold text-[#397452]">[{citation.reference}]</span>{sourceUrl ? <a href={sourceUrl} target="_blank" rel="noopener noreferrer" className="underline decoration-[#adc7b4] underline-offset-2 hover:text-[#1d5d3d]">{citation.title}<span className="ml-1" aria-hidden="true">↗</span></a> : <span>{citation.title} · source link unavailable</span>}</li>;
                })}</ul></div>}
              </div>
            </div>)}
            {busy && <div className="flex justify-start"><div className="rounded-2xl rounded-bl-md bg-[#f3f6f3] px-5 py-4 text-sm text-[#68786e]" role="status"><span className="mr-2 inline-flex gap-1 align-middle"><span className="copilot-dot" /><span className="copilot-dot copilot-dot-delay" /><span className="copilot-dot copilot-dot-late" /></span>Copilot is thinking…</div></div>}
            <div ref={bottomRef} />
          </div>}
        </div>

        <div className="border-t border-[#edf0ed] bg-[#fcfdfc] px-4 py-4 sm:px-7 sm:py-5">
          {error && <p role="alert" className="mx-auto mb-3 max-w-2xl rounded-xl border border-rose-200 bg-rose-50 px-4 py-3 text-sm text-rose-800">{error}</p>}
          <form onSubmit={submit} className="mx-auto max-w-2xl">
            <label htmlFor="copilot-message" className="sr-only">Your question</label>
            <div className="flex items-end gap-2 rounded-2xl border border-[#dce5de] bg-white p-2 shadow-sm transition focus-within:border-[#8fb89c] focus-within:ring-4 focus-within:ring-[#4b8e68]/10">
              <textarea id="copilot-message" value={draft} onChange={(event) => setDraft(event.target.value)} maxLength={2000} rows={2} placeholder="Ask a question about money…" disabled={busy} className="max-h-36 min-h-12 flex-1 resize-y bg-transparent px-3 py-2 text-sm leading-5 text-[#26352c] outline-none placeholder:text-[#9aa59d] disabled:opacity-60" />
              <button type="submit" disabled={busy || !draft.trim()} aria-label="Send message" className="grid size-11 shrink-0 place-items-center rounded-xl bg-[#1b553e] text-white transition hover:bg-[#226b4d] disabled:cursor-not-allowed disabled:bg-[#c9d5cd]"><svg aria-hidden="true" viewBox="0 0 24 24" className="size-5" fill="none" stroke="currentColor" strokeWidth="2" strokeLinecap="round" strokeLinejoin="round"><path d="m5 12 14-7-4 14-3.5-6.5L5 12Z" /><path d="m11.5 12.5 4-4" /></svg></button>
            </div>
            <div className="mt-2 flex flex-wrap items-center justify-between gap-x-4 gap-y-1 px-1 text-[11px] leading-5 text-[#8a968e]"><span>Enter sends · Shift+Enter adds a line</span><span>{draft.length}/2,000</span></div>
          </form>
          <p className="mx-auto mt-3 max-w-2xl text-center text-[11px] leading-5 text-[#87938b]">Informational only; not financial, investment, tax, or legal advice. Avoid sharing passwords, card numbers, or account credentials. Account answers use selected read-only summaries and may exclude uncategorized activity.</p>
        </div>
      </section>
    </div>
  </main>;
}

function safeCitationUrl(value: string) {
  try {
    const parsed = new URL(value);
    return parsed.protocol === "https:" ? parsed.toString() : null;
  } catch { return null; }
}

function SendTransferPage() {
  const { token } = useAuth();
  const navigate = useNavigate();
  const [wallet, setWallet] = useState<Awaited<ReturnType<typeof api.getWallet>> | null>(null);
  const [loading, setLoading] = useState(true);
  const [walletMissing, setWalletMissing] = useState(false);
  const [phase, setPhase] = useState<"form" | "confirm" | "sending" | "retry" | "success">("form");
  const [destinationWalletId, setDestinationWalletId] = useState("");
  const [savedRecipients, setSavedRecipients] = useState<Awaited<ReturnType<typeof api.getSavedRecipients>>>([]);
  const [recipientAlias, setRecipientAlias] = useState("");
  const [recipientSaved, setRecipientSaved] = useState(false);
  const [amount, setAmount] = useState("");
  const [pending, setPending] = useState<TransferAttempt | null>(null);
  const [transferId, setTransferId] = useState("");
  const [error, setError] = useState("");

  useEffect(() => {
    if (!token) return;
    let active = true;
    api.getWallet(token).then((currentWallet) => {
      if (!active) return;
      setWallet(currentWallet);
      void api.getSavedRecipients(token).then((rows) => { if (active) setSavedRecipients(rows); });
      const saved = sessionStorage.getItem(`finpilot.pending-transfer.${currentWallet.id}`);
      if (saved) {
        try {
          const attempt = JSON.parse(saved) as TransferAttempt;
          if (attempt.idempotencyKey && attempt.destinationWalletId && attempt.amountMinor > 0) {
            setPending(attempt); setDestinationWalletId(attempt.destinationWalletId);
            setAmount(minorToAmount(attempt.amountMinor)); setPhase("retry");
            setError("A transfer attempt is awaiting confirmation. Retry the same request to safely confirm its status.");
          } else sessionStorage.removeItem(`finpilot.pending-transfer.${currentWallet.id}`);
        } catch { sessionStorage.removeItem(`finpilot.pending-transfer.${currentWallet.id}`); }
      }
    }).catch((cause: unknown) => {
      if (!active) return;
      if (cause instanceof ApiError && cause.status === 404) setWalletMissing(true);
      else setError(cause instanceof Error ? cause.message : "Your wallet could not be loaded.");
    }).finally(() => { if (active) setLoading(false); });
    return () => { active = false; };
  }, [token]);

  async function execute(attempt: TransferAttempt) {
    if (!token || !wallet) return;
    const storageKey = `finpilot.pending-transfer.${wallet.id}`;
    setPending(attempt); setError(""); setPhase("sending");
    sessionStorage.setItem(storageKey, JSON.stringify(attempt));
    try {
      const response = await api.createTransfer(token, {
        destinationWalletId: attempt.destinationWalletId,
        amountMinor: attempt.amountMinor,
      }, attempt.idempotencyKey);
      sessionStorage.removeItem(storageKey);
      setTransferId(response.id); setPending(null); setPhase("success");
    } catch (cause) {
      const status = cause instanceof ApiError ? cause.status : 0;
      const message = cause instanceof ApiError && cause.fieldErrors.length
        ? `${cause.message} ${cause.fieldErrors.map((item) => `${item.field}: ${item.message}`).join("; ")}`
        : cause instanceof Error ? cause.message : "The transfer could not be completed.";
      if (status === 0 || status >= 500 || status === 408) {
        setError(`${message} The result may still be processing. Retry the same request; it uses the same idempotency key.`);
        setPhase("retry");
      } else {
        sessionStorage.removeItem(storageKey); setPending(null); setError(message); setPhase("form");
      }
    }
  }

  function review(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); setError("");
    if (!wallet) return;
    const destination = destinationWalletId.trim();
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(destination)) {
      setError("Enter a valid destination wallet ID."); return;
    }
    if (destination.toLowerCase() === wallet.id.toLowerCase()) { setError("Choose a different wallet. You can’t send money to yourself."); return; }
    const amountMinor = amountToMinor(amount);
    if (amountMinor === null) { setError("Enter an amount greater than zero with up to two decimal places."); return; }
    if (amountMinor > wallet.balanceMinor) { setError("This amount is higher than your available balance."); return; }
    setDestinationWalletId(destination); setPhase("confirm");
  }

  async function confirmTransfer() {
    if (!wallet) return;
    const amountMinor = amountToMinor(amount);
    if (amountMinor === null) { setPhase("form"); setError("Enter a valid amount before confirming."); return; }
    await execute({ destinationWalletId: destinationWalletId.trim(), amountMinor, idempotencyKey: crypto.randomUUID() });
  }

  async function saveSuccessfulRecipient() {
    if (!token || !destinationWalletId || !recipientAlias.trim()) { setError("Enter a name for this recipient."); return; }
    try {
      const saved = await api.saveRecipient(token, destinationWalletId, recipientAlias.trim());
      setSavedRecipients((current) => [saved, ...current.filter((item) => item.id !== saved.id)]);
      setRecipientSaved(true); setError("");
    } catch (cause) { setError(cause instanceof Error ? cause.message : "Recipient could not be saved."); }
  }

  async function removeSavedRecipient(id: string) {
    if (!token) return;
    try { await api.deleteRecipient(token, id); setSavedRecipients((current) => current.filter((item) => item.id !== id)); }
    catch (cause) { setError(cause instanceof Error ? cause.message : "Recipient could not be removed."); }
  }

  const returnToDashboard = () => navigate("/dashboard", { replace: true });
  return <main className="min-h-screen bg-[#f4f6f3] text-[#18221d]">
    <header className="bg-[#f4f6f3] px-5 pt-5 sm:px-8"><div className="nav-shell mx-auto max-w-7xl rounded-[26px] border border-[#dce5de] bg-white px-4 py-4 text-[#18221d] shadow-[0_14px_38px_rgba(25,55,37,0.07)] sm:px-5 sm:py-5"><div className="flex items-center justify-between"><Brand /><Link to="/wallet" className="rounded-full bg-[#eef4ef] px-3 py-1.5 text-xs font-medium text-[#607168] hover:bg-[#e3eee5]">← Back to wallet</Link></div><nav aria-label="Main navigation" className="app-nav mt-4 grid grid-cols-3 gap-2 border-t border-[#e8eee9] pt-4 text-center sm:mt-5 sm:gap-3 sm:pt-5 md:grid-cols-7">{dashboardNavigation.map((item) => <Link key={item.id} to={item.path} className="flex min-h-[76px] flex-col items-center justify-center gap-2 rounded-2xl px-2 py-3 text-sm text-[#66756c] transition hover:bg-[#f5f8f5] hover:text-[#18221d]"><NavigationIcon section={item.id} /><span>{item.label}</span></Link>)}</nav></div></header>
    <div className="mx-auto max-w-6xl px-5 pb-16 pt-9 sm:px-8 sm:pt-12">
      <p className="text-sm font-medium text-[#738078]">Wallet transfer</p><h1 className="mt-1 text-3xl font-semibold tracking-tight text-[#16221b] sm:text-4xl">Send money</h1>
      <p className="mt-2 max-w-xl text-sm leading-6 text-[#738078]">Send simulated funds to another FinPilot wallet. You’ll review every detail before it is submitted.</p>
      {loading ? <div aria-label="Loading wallet" className="mt-8 h-72 animate-pulse rounded-3xl bg-white" />
        : error && phase === "form" && !wallet ? <section role="alert" className="mt-8 rounded-2xl border border-rose-200 bg-white p-6 text-sm text-rose-700">{error}<button onClick={() => window.location.reload()} className="ml-3 font-semibold underline">Reload</button></section>
        : walletMissing ? <section className="mt-8 rounded-3xl border border-[#e0e7e1] bg-white p-8 text-center"><h2 className="text-lg font-semibold">Create a wallet first</h2><p className="mt-2 text-sm text-[#738078]">A wallet is needed before you can send money.</p><Link to="/dashboard" className="mt-5 inline-flex rounded-xl bg-[#173d2d] px-5 py-3 text-sm font-semibold text-white">Set up wallet</Link></section>
        : wallet ? <div className="mt-8 grid gap-6 lg:grid-cols-[minmax(0,1fr)_320px]">
          <section className="rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm sm:p-8">
            {phase === "success" ? <div className="py-8 text-center"><div className="mx-auto grid size-14 place-items-center rounded-full bg-[#e7f4eb] text-2xl font-semibold text-[#26734f]">✓</div><p className="mt-5 text-xs font-semibold uppercase tracking-[0.18em] text-[#44815d]">Transfer complete</p><h2 className="mt-2 text-2xl font-semibold">Money is on its way.</h2><p className="mt-3 text-sm text-[#738078]">Your simulated transfer was recorded successfully.</p><p className="mt-3 break-all font-mono text-xs text-[#87928b]">Reference: {transferId}</p>{!recipientSaved && <div className="mx-auto mt-6 max-w-sm space-y-2 text-left"><label className="block text-sm font-medium">Save recipient for next time<input value={recipientAlias} onChange={(event) => setRecipientAlias(event.target.value)} maxLength={80} placeholder="e.g. Maya" className="mt-2 w-full rounded-lg border border-[#dce4dd] px-3 py-2" /></label><button onClick={() => void saveSuccessfulRecipient()} className="w-full rounded-lg border border-[#dce4dd] px-3 py-2 text-sm font-semibold">Save recipient</button>{error && <p role="alert" className="text-sm text-rose-700">{error}</p>}</div>}{recipientSaved && <p role="status" className="mt-4 text-sm text-[#26734f]">Recipient saved for future transfers.</p>}<button onClick={returnToDashboard} className="mt-7 rounded-xl bg-[#173d2d] px-5 py-3 text-sm font-semibold text-white">Return to overview</button></div>
              : phase === "confirm" || phase === "sending" || phase === "retry" ? <>
                <p className="text-xs font-semibold uppercase tracking-[0.16em] text-[#44815d]">{phase === "confirm" ? "Step 2 of 2" : phase === "sending" ? "Submitting securely" : "Retry safely"}</p>
                <h2 className="mt-2 text-xl font-semibold">{phase === "confirm" ? "Review your transfer" : phase === "sending" ? "Sending your transfer…" : "Check transfer status"}</h2>
                <div className="mt-6 divide-y divide-[#edf0ed] rounded-2xl border border-[#e8ede9] px-5">
                  <ReviewLine label="From" value={`Your ${wallet.currency} wallet`} />
                  <ReviewLine label="To wallet" value={`${savedRecipients.find((recipient) => recipient.recipientWalletId === (pending?.destinationWalletId ?? destinationWalletId))?.alias ?? "Recipient"} · ${pending?.destinationWalletId ?? destinationWalletId}`} mono />
                  <ReviewLine label="Amount" value={formatMoney(pending?.amountMinor ?? amountToMinor(amount) ?? 0, wallet.currency)} strong />
                  <ReviewLine label="Transfer fee" value="No fee" />
                </div>
                {error && <p role="alert" className="mt-5 rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm leading-5 text-amber-900">{error}</p>}
                {phase === "confirm" ? <div className="mt-6 flex gap-3"><button onClick={() => setPhase("form")} className="flex-1 rounded-xl border border-[#dce4dd] px-4 py-3 text-sm font-semibold text-[#48564e] hover:bg-[#f5f7f5]">Edit details</button><button onClick={() => void confirmTransfer()} className="flex-1 rounded-xl bg-[#173d2d] px-4 py-3 text-sm font-semibold text-white hover:bg-[#20543d]">Confirm and send</button></div>
                  : phase === "retry" ? <button onClick={() => pending && void execute(pending)} className="mt-6 w-full rounded-xl bg-[#173d2d] px-4 py-3 text-sm font-semibold text-white hover:bg-[#20543d]">Retry same transfer</button>
                  : <div className="mt-6 h-1.5 overflow-hidden rounded-full bg-[#e7eee9]"><div className="h-full w-2/3 animate-pulse rounded-full bg-[#41805c]" /></div>}
              </> : <>
                <p className="text-xs font-semibold uppercase tracking-[0.16em] text-[#44815d]">Step 1 of 2</p><h2 className="mt-2 text-xl font-semibold">Transfer details</h2>
                <form className="mt-6 space-y-5" onSubmit={review}>
                  {error && <FormError message={error} />}
                  {savedRecipients.length > 0 && <label className="block space-y-2 text-sm font-medium text-[#39483f]"><span>Saved recipient</span><select value={destinationWalletId} onChange={(event) => { const recipient = savedRecipients.find((item) => item.recipientWalletId === event.target.value); setDestinationWalletId(event.target.value); setRecipientAlias(recipient?.alias ?? ""); setRecipientSaved(false); }} className="w-full rounded-xl border border-[#dfe6e0] bg-white px-4 py-3"><option value="">Choose a saved recipient</option>{savedRecipients.map((recipient) => <option key={recipient.id} value={recipient.recipientWalletId}>{recipient.alias}</option>)}</select><span className="flex flex-wrap gap-2">{savedRecipients.map((recipient) => <button type="button" key={recipient.id} onClick={() => void removeSavedRecipient(recipient.id)} className="text-xs font-normal text-[#738078] underline">Remove {recipient.alias}</button>)}</span></label>}
                  <label className="block space-y-2 text-sm font-medium text-[#39483f]"><span>Destination wallet ID</span><input value={destinationWalletId} onChange={(event) => setDestinationWalletId(event.target.value)} autoComplete="off" placeholder="Paste the recipient wallet ID" className="w-full rounded-xl border border-[#dfe6e0] bg-white px-4 py-3 font-mono text-sm outline-none placeholder:font-sans placeholder:text-[#a1aaa4] focus:border-[#4b8e68] focus:ring-4 focus:ring-[#4b8e68]/10" /></label>
                  <label className="block space-y-2 text-sm font-medium text-[#39483f]"><span>Amount</span><div className="flex overflow-hidden rounded-xl border border-[#dfe6e0] focus-within:border-[#4b8e68] focus-within:ring-4 focus-within:ring-[#4b8e68]/10"><span className="grid min-w-16 place-items-center border-r border-[#e8ede9] bg-[#f8faf8] px-3 text-sm font-semibold text-[#738078]">{wallet.currency}</span><input value={amount} onChange={(event) => setAmount(event.target.value)} inputMode="decimal" autoComplete="off" placeholder="0.00" className="min-w-0 flex-1 px-4 py-3 text-lg tabular-nums outline-none placeholder:text-[#b1bab4]" /></div><span className="block text-xs font-normal text-[#87928b]">Available: {formatMoney(wallet.balanceMinor, wallet.currency)}</span></label>
                  <button className="w-full rounded-xl bg-[#173d2d] px-4 py-3.5 text-sm font-semibold text-white hover:bg-[#20543d]">Review transfer</button>
                </form>
              </>}
          </section>
          <aside className="h-fit rounded-3xl border border-[#e0e7e1] bg-white p-6 shadow-sm"><p className="text-sm font-semibold">Before you send</p><ul className="mt-4 space-y-3 text-sm leading-5 text-[#738078]"><li className="flex gap-2"><span className="text-[#43815b]">✓</span>Check the destination wallet ID carefully.</li><li className="flex gap-2"><span className="text-[#43815b]">✓</span>Transfers require matching wallet currencies.</li><li className="flex gap-2"><span className="text-[#43815b]">✓</span>Your balance and activity update after confirmation.</li></ul><div className="mt-6 rounded-xl bg-[#f2f6f2] p-4 text-xs leading-5 text-[#6c7b71]">FinPilot uses simulated balances. Every transfer is reviewed before submission and can be retried safely.</div></aside>
        </div> : null}
    </div>
  </main>;
}

function ReviewLine({ label, value, mono = false, strong = false }: { label: string; value: string; mono?: boolean; strong?: boolean }) {
  return <div className="flex items-center justify-between gap-4 py-4"><span className="shrink-0 text-sm text-[#738078]">{label}</span><span className={`${mono ? "break-all font-mono text-xs" : "text-sm"} ${strong ? "text-lg font-semibold text-[#18221d]" : "font-medium text-[#39483f]"} text-right`}>{value}</span></div>;
}

function amountToMinor(value: string): number | null {
  const normalized = value.trim();
  if (!/^\d+(?:\.\d{0,2})?$/.test(normalized)) return null;
  const [whole, fraction = ""] = normalized.split(".");
  const minor = Number(whole) * 100 + Number(fraction.padEnd(2, "0"));
  return Number.isSafeInteger(minor) && minor > 0 ? minor : null;
}

function minorToAmount(value: number) {
  return (value / 100).toFixed(2);
}

function DashboardSkeleton() {
  return <div aria-label="Loading wallet" className="animate-pulse">
    <div className="grid gap-5 lg:grid-cols-[1.55fr_1fr]"><div className="h-[285px] rounded-3xl bg-[#dce7df]" /><div className="h-[285px] rounded-3xl bg-white" /></div>
    <div className="mt-9 rounded-3xl border border-[#e0e7e1] bg-white p-7"><div className="h-5 w-40 rounded bg-[#e8ede9]" /><div className="mt-6 space-y-4">{[1, 2, 3].map((row) => <div key={row} className="h-14 rounded-xl bg-[#f0f3f1]" />)}</div></div>
  </div>;
}

function ActivitySkeleton() {
  return <div aria-label="Loading recent activity" className="animate-pulse divide-y divide-[#edf0ed]">{[1, 2, 3].map((row) => <div key={row} className="flex items-center gap-4 px-6 py-5 sm:px-8"><div className="size-10 rounded-full bg-[#edf1ee]" /><div className="flex-1"><div className="h-3 w-32 rounded bg-[#edf1ee]" /><div className="mt-2 h-3 w-24 rounded bg-[#f2f4f2]" /></div><div className="h-4 w-20 rounded bg-[#edf1ee]" /></div>)}</div>;
}

function Metric({ label, value }: { label: string; value: string }) {
  return <div className="rounded-xl bg-[#f6f8f6] p-3"><p className="text-xs text-[#738078]">{label}</p><p className="mt-1 truncate text-sm font-semibold tabular-nums">{value}</p></div>;
}

function TransferRow({ transfer, onSelect }: { transfer: Awaited<ReturnType<typeof api.getTransactions>>["items"][number]; onSelect: () => void }) {
  const incoming = transfer.direction === "INCOMING";
  const amount = formatMajorMoney(transfer.amount, transfer.currency);
  return <button type="button" onClick={onSelect} className="flex w-full items-center gap-4 px-6 py-4 text-left hover:bg-[#f8faf8] sm:px-8 sm:py-[18px]">
    <div className={`grid size-10 shrink-0 place-items-center rounded-full ${incoming ? "bg-[#e7f4eb] text-[#26734f]" : "bg-[#f0f2f0] text-[#59665e]"}`} aria-hidden="true">{incoming ? "↓" : "↑"}</div>
    <div className="min-w-0 flex-1"><div className="flex flex-wrap items-center gap-x-2 gap-y-1"><p className="text-sm font-semibold">{incoming ? "Received transfer" : "Sent transfer"}</p><span className={`rounded-full px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wide ${transfer.status === "COMPLETED" ? "bg-[#edf5ef] text-[#397452]" : "bg-[#f4f0e4] text-[#86733d]"}`}>{transfer.status.toLowerCase()}</span>{transfer.reversed && <span className="rounded-full bg-[#f4f0e4] px-2 py-0.5 text-[10px] font-semibold text-[#86733d]">reversed</span>}</div><p className="mt-1 truncate text-xs text-[#87928b]">{transfer.counterpartyLabel} · {formatDate(transfer.createdAt, true)}{transfer.categoryName ? ` · ${transfer.categoryName}` : ""}</p></div>
    <p className={`shrink-0 text-sm font-semibold tabular-nums ${incoming ? "text-[#26734f]" : "text-[#26332b]"}`}>{incoming ? "+" : "−"}{amount}</p>
  </button>;
}

function formatMoney(minorUnits: number, currency: string) {
  return new Intl.NumberFormat("en-US", { style: "currency", currency, minimumFractionDigits: 2 }).format(minorUnits / 100);
}

function formatMajorMoney(amount: number, currency: string) {
  return new Intl.NumberFormat("en-US", { style: "currency", currency, minimumFractionDigits: 2 }).format(amount);
}

function formatDate(value: string, compact = false) {
  return new Intl.DateTimeFormat("en-US", compact
    ? { month: "short", day: "numeric", year: "numeric" }
    : { month: "long", day: "numeric", year: "numeric" }).format(new Date(value));
}

export default function App() {
  return <Routes>
    <Route path="/login" element={<LoginPage />} />
    <Route path="/register" element={<RegisterPage />} />
    <Route element={<RequireAuth />}>
      <Route path="/dashboard" element={<DashboardPage section="overview" />} />
      <Route path="/analytics" element={<DashboardPage section="analytics" />} />
      <Route path="/transactions" element={<DashboardPage section="transactions" />} />
      <Route path="/wallet" element={<DashboardPage section="wallet" />} />
      <Route path="/budgets" element={<DashboardPage section="budgets" />} />
      <Route path="/goals" element={<DashboardPage section="goals" />} />
      <Route path="/copilot" element={<CopilotPage />} />
      <Route path="/transfer" element={<SendTransferPage />} />
    </Route>
    <Route path="/" element={<Navigate to="/dashboard" replace />} />
    <Route path="*" element={<Navigate to="/" replace />} />
  </Routes>;
}
