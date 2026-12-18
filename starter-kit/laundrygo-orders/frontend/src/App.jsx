import { useEffect, useState } from "react";
import {
  createOrder,
  fetchCustomers,
  fetchHealth,
  fetchOrderHistory,
  fetchOrders,
  fetchServiceTypes,
  fetchPickupReport,
  markOrderReady,
  pickupOrder,
  rescheduleOrder,
} from "./api/ordersApi";

const INITIAL_FORM = {
  customerId: "1",
  serviceType: "WASH_FOLD",
  weightKg: "3",
  washDate: "2026-12-28",
};

const STATUS_LABELS = {
  RECEIVED: "Đã nhận đồ",
  READY: "Giặt xong",
  PICKED_UP: "Khách đã lấy",
  CANCELLED: "Đã huỷ",
};

const PAYMENT_LABELS = {
  CASH: "Tiền mặt",
  CARD: "Thẻ",
  TRANSFER: "Chuyển khoản",
  E_WALLET: "Ví điện tử",
};

const money = (value) => `${Number(value || 0).toLocaleString("vi-VN")} VND`;

export default function App() {
  const [today, setToday] = useState("...");
  const [serviceTypes, setServiceTypes] = useState([]);
  const [customers, setCustomers] = useState([]);
  const [orders, setOrders] = useState([]);
  const [form, setForm] = useState(INITIAL_FORM);
  const [filters, setFilters] = useState({ status: "", serviceType: "", washDate: "" });
  const [banner, setBanner] = useState(null);
  const [rescheduleDrafts, setRescheduleDrafts] = useState({});
  const [historyOrderId, setHistoryOrderId] = useState(null);
  const [historyRows, setHistoryRows] = useState([]);
  const [pickupDrafts, setPickupDrafts] = useState({});
  const [lostDrafts, setLostDrafts] = useState({});
  const [reportRange, setReportRange] = useState({ from: "2026-12-01", to: "2026-12-31" });
  const [report, setReport] = useState(null);

  async function refreshList(nextFilters = filters) {
    try {
      const [healthData, ordersData] = await Promise.all([fetchHealth(), fetchOrders(nextFilters)]);
      setToday(healthData.today);
      setOrders(ordersData.orders);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  useEffect(() => {
    refreshList();
    Promise.all([fetchServiceTypes(), fetchCustomers()])
      .then(([serviceData, customerData]) => {
        setServiceTypes(serviceData.serviceTypes);
        setCustomers(customerData.customers);
      })
      .catch((err) => setBanner({ type: "err", text: err.message }));
    loadReport();
  }, []);

  async function handleCreate(event) {
    event.preventDefault();
    try {
      const payload = { ...form, customerId: Number(form.customerId), weightKg: Number(form.weightKg) };
      const data = await createOrder(payload);
      setBanner({ type: "ok", text: `Đã tạo đơn #${data.order.id}` });
      setForm(INITIAL_FORM);
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  function changeFilter(field, value) {
    const next = { ...filters, [field]: value };
    setFilters(next);
    refreshList(next);
  }

  async function handleMarkReady(orderId) {
    try {
      const data = await markOrderReady(orderId);
      setBanner({ type: "ok", text: `Đơn #${data.order.id} đã giặt xong, hạn lấy ${data.order.pickupDeadline}` });
      await refreshList();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleReschedule(orderId) {
    const newWashDate = rescheduleDrafts[orderId];
    if (!newWashDate) {
      setBanner({ type: "err", text: "Chọn ngày giặt mới trước khi dời lịch" });
      return;
    }
    try {
      const data = await rescheduleOrder(orderId, newWashDate);
      setBanner({
        type: "ok",
        text: `Đã dời đơn #${data.order.id} sang ${data.order.washDate} (tổng phí dời lịch: ${money(data.order.rescheduleFee)})`,
      });
      setRescheduleDrafts((prev) => ({ ...prev, [orderId]: "" }));
      await refreshList();
      if (historyOrderId === orderId) {
        await handleToggleHistory(orderId, true);
      }
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function loadReport(range = reportRange) {
    try {
      const data = await fetchPickupReport(range.from, range.to);
      setReport(data);
      return true;
    } catch (err) {
      setReport(null);
      setBanner({ type: "err", text: err.message });
      return false;
    }
  }

  async function handlePickup(orderId) {
    const method = pickupDrafts[orderId];
    if (!method) {
      setBanner({ type: "err", text: "Chọn hình thức thanh toán trước khi lấy đồ" });
      return;
    }
    try {
      const data = await pickupOrder(orderId, method, lostDrafts[orderId]);
      const o = data.order;
      const total = o.washFee + o.rescheduleFee + o.storageFee;
      setBanner({
        type: "ok",
        text: `Đơn #${o.id} đã lấy. Tổng thu ${money(total)} (phí lưu kho ${money(o.storageFee)}), điểm thưởng +${o.pointsEarned}`,
      });
      setPickupDrafts((prev) => ({ ...prev, [orderId]: "" }));
      setLostDrafts((prev) => ({ ...prev, [orderId]: "" }));
      await refreshList();
      fetchCustomers().then((d) => setCustomers(d.customers)).catch(() => { });
      if (report) await loadReport();
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  async function handleToggleHistory(orderId, forceOpen = false) {
    if (!forceOpen && historyOrderId === orderId) {
      setHistoryOrderId(null);
      setHistoryRows([]);
      return;
    }
    try {
      const data = await fetchOrderHistory(orderId);
      setHistoryOrderId(orderId);
      setHistoryRows(data.history);
    } catch (err) {
      setBanner({ type: "err", text: err.message });
    }
  }

  return (
    <div>
      <h1>LaundryGo</h1>
      <div className="meta">Quản lý đơn giặt là · Ngày hệ thống: {today}</div>

      {banner && <div className={`banner ${banner.type}`}>{banner.text}</div>}

      <div className="card">
        <h3>Tạo đơn giặt</h3>
        <form className="form-grid" onSubmit={handleCreate}>
          <select value={form.customerId} onChange={(e) => setForm({ ...form, customerId: e.target.value })}>
            {customers.map((customer) => (
              <option key={customer.id} value={customer.id}>{customer.name} ({customer.points} điểm)</option>
            ))}
          </select>
          <select value={form.serviceType} onChange={(e) => setForm({ ...form, serviceType: e.target.value })}>
            {serviceTypes.map((service) => (
              <option key={service.id} value={service.code}>
                {service.name} ({money(service.pricePerKg)}/kg)
              </option>
            ))}
          </select>
          <label>
            Số kg <input type="number" min="1" max="20" value={form.weightKg} onChange={(e) => setForm({ ...form, weightKg: e.target.value })} />
          </label>
          <label>
            Ngày giặt <input type="date" value={form.washDate} onChange={(e) => setForm({ ...form, washDate: e.target.value })} />
          </label>
          <span />
          <button type="submit">Tạo đơn</button>
        </form>
      </div>

      <div className="card">
        <div className="filter-row">
          <select value={filters.status} onChange={(e) => changeFilter("status", e.target.value)}>
            <option value="">Tất cả trạng thái</option>
            {Object.entries(STATUS_LABELS).map(([value, label]) => (
              <option key={value} value={value}>{label}</option>
            ))}
          </select>
          <select value={filters.serviceType} onChange={(e) => changeFilter("serviceType", e.target.value)}>
            <option value="">Tất cả dịch vụ</option>
            {serviceTypes.map((service) => (
              <option key={service.id} value={service.code}>{service.name}</option>
            ))}
          </select>
          <label>
            Ngày giặt <input type="date" value={filters.washDate} onChange={(e) => changeFilter("washDate", e.target.value)} />
          </label>
        </div>
        <table>
          <thead>
            <tr>
              <th>ID</th><th>Khách</th><th>Dịch vụ</th><th>Số kg</th><th>Ngày giặt</th><th>Tiền giặt</th><th>Hạn lấy</th><th>Phí lưu kho</th><th>Điểm</th><th>Thanh toán</th><th>Trạng thái</th><th>Hành động</th>
            </tr>
          </thead>
          <tbody>
            {orders.map((order) => (
              <tr key={order.id}>
                <td>{order.id}</td>
                <td>{order.customer?.name}</td>
                <td>{order.serviceType?.name}</td>
                <td>{order.weightKg}</td>
                <td>{order.washDate}</td>
                <td>{money(order.washFee)}</td>
                <td>{order.pickupDeadline || ""}</td>
                <td>{order.status === "PICKED_UP" ? money(order.storageFee) : ""}</td>
                <td>{order.status === "PICKED_UP" ? order.pointsEarned : ""}</td>
                <td>{PAYMENT_LABELS[order.paymentMethod] || ""}</td>
                <td>{STATUS_LABELS[order.status] || order.status}</td>
                <td className="actions-cell">
                  {order.status === "RECEIVED" && (
                    <>
                      <button
                        type="button"
                        disabled={order.washDate > today}
                        title={order.washDate > today ? "Chưa tới ngày giặt" : ""}
                        onClick={() => handleMarkReady(order.id)}
                      >
                        Giặt xong
                      </button>
                      <input
                        type="date"
                        value={rescheduleDrafts[order.id] || ""}
                        onChange={(e) => setRescheduleDrafts((prev) => ({ ...prev, [order.id]: e.target.value }))}
                      />
                      <button
                        type="button"
                        disabled={order.rescheduleCount >= 2}
                        title={order.rescheduleCount >= 2 ? "Đã dời tối đa 2 lần" : ""}
                        onClick={() => handleReschedule(order.id)}
                      >
                        Dời lịch
                      </button>
                    </>
                  )}
                  {order.status === "READY" && (
                    <>
                      <select
                        value={pickupDrafts[order.id] || ""}
                        onChange={(e) => setPickupDrafts((prev) => ({ ...prev, [order.id]: e.target.value }))}
                      >
                        <option value="">Thanh toán...</option>
                        {Object.entries(PAYMENT_LABELS).map(([value, label]) => (
                          <option key={value} value={value}>{label}</option>
                        ))}
                      </select>
                      <input
                        type="number"
                        className="lost-input"
                        min="0"
                        placeholder="Kg thất lạc"
                        title="Tuỳ chọn: số kg đồ bị thất lạc"
                        value={lostDrafts[order.id] || ""}
                        onChange={(e) => setLostDrafts((prev) => ({ ...prev, [order.id]: e.target.value }))}
                      />
                      <button type="button" onClick={() => handlePickup(order.id)}>Lấy đồ</button>
                    </>
                  )}
                  <button type="button" onClick={() => handleToggleHistory(order.id)}>
                    {historyOrderId === order.id ? "Ẩn lịch sử" : "Lịch sử"}
                  </button>
                </td>
              </tr>
            ))}
          </tbody>
        </table>

        {historyOrderId && (
          <div className="history-panel">
            <h4>Lịch sử dời lịch — đơn #{historyOrderId}</h4>
            {historyRows.length === 0 ? (
              <p>Đơn này chưa từng được dời lịch.</p>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th>Ngày giặt cũ</th><th>Ngày giặt mới</th><th>Số ngày dời</th><th>Phí</th><th>Thời điểm dời</th>
                  </tr>
                </thead>
                <tbody>
                  {historyRows.map((row) => (
                    <tr key={row.id}>
                      <td>{row.oldWashDate}</td>
                      <td>{row.newWashDate}</td>
                      <td>{row.movedDays}</td>
                      <td>{money(row.fee)}</td>
                      <td>{row.createdAt}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </div>
        )}
      </div>

      <div className="card" id="pickup-report">
        <h3>Báo cáo lấy đồ</h3>
        <div className="filter-row">
          <label>
            Từ ngày <input type="date" value={reportRange.from} onChange={(e) => setReportRange({ ...reportRange, from: e.target.value })} />
          </label>
          <label>
            Đến ngày <input type="date" value={reportRange.to} onChange={(e) => setReportRange({ ...reportRange, to: e.target.value })} />
          </label>
          <button type="button" onClick={() => loadReport()}>Xem báo cáo</button>
        </div>
        {report && (
          <>
            <div className="report-summary">
              <div><strong>{report.pickedUpCount}</strong><span>Đơn đã lấy</span></div>
              <div><strong>{report.lateCount}</strong><span>Đơn lấy trễ</span></div>
              <div><strong>{money(report.totalAmount)}</strong><span>Tổng tiền</span></div>
            </div>
            {report.customers.length === 0 ? (
              <p>Không có đơn nào được lấy trong khoảng {report.from} đến {report.to}.</p>
            ) : (
              <table>
                <thead>
                  <tr>
                    <th>Khách</th><th>Đơn đã lấy</th><th>Đơn trễ</th><th>Tiền giặt</th><th>Phí dời lịch</th><th>Phí lưu kho</th><th>Tổng tiền</th><th>Điểm</th>
                  </tr>
                </thead>
                <tbody>
                  {report.customers.map((row) => (
                    <tr key={row.customerId}>
                      <td>{row.customerName}</td>
                      <td>{row.pickedUpCount}</td>
                      <td>{row.lateCount}</td>
                      <td>{money(row.washFee)}</td>
                      <td>{money(row.rescheduleFee)}</td>
                      <td>{money(row.storageFee)}</td>
                      <td><strong>{money(row.totalAmount)}</strong></td>
                      <td>{row.pointsEarned}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            )}
          </>
        )}
      </div>
    </div>
  );
}