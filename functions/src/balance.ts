/**
 * Số dư ròng theo DAC_TA_V7 Mục 7.2 (computeNetBalances), viết lại cho server để deleteTrip kiểm tra (Mục 12.6).
 * Khoản chi có tổng splits khác amount bị loại như ở client. Tiền là số nguyên VNĐ.
 */
export interface ExpenseRecord {
  payerId: string;
  amount: number;
  splits: Record<string, number>;
}

export interface SettlementRecord {
  fromId: string;
  toId: string;
  amount: number;
}

export function isValidExpense(e: ExpenseRecord): boolean {
  const values = Object.values(e.splits);
  return (
    Number.isInteger(e.amount) &&
    e.amount > 0 &&
    values.every((v) => Number.isInteger(v) && v >= 0) &&
    values.reduce((a, b) => a + b, 0) === e.amount
  );
}

export function computeNetBalances(
  approvedMemberIds: string[],
  expenses: ExpenseRecord[],
  settlements: SettlementRecord[],
): Map<string, number> {
  const net = new Map<string, number>(approvedMemberIds.map((id) => [id, 0]));
  const add = (id: string, delta: number) => net.set(id, (net.get(id) ?? 0) + delta);
  for (const e of expenses.filter(isValidExpense)) {
    add(e.payerId, e.amount);
    for (const [member, share] of Object.entries(e.splits)) add(member, -share);
  }
  for (const tx of settlements) {
    add(tx.fromId, tx.amount);
    add(tx.toId, -tx.amount);
  }
  return net;
}

/** Số thành viên còn số dư ròng khác 0. */
export function countUnsettled(net: Map<string, number>): number {
  let count = 0;
  for (const value of net.values()) if (value !== 0) count++;
  return count;
}
