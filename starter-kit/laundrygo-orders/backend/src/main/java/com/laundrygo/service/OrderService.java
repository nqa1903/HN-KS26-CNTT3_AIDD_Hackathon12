package com.laundrygo.service;

import com.laundrygo.dto.CreateOrderRequest;
import com.laundrygo.dto.PickupOrderRequest;
import com.laundrygo.dto.PickupReport;
import com.laundrygo.exception.ApiException;
import com.laundrygo.model.Customer;
import com.laundrygo.model.LaundryOrder;
import com.laundrygo.model.OrderStatus;
import com.laundrygo.model.PaymentMethod;
import com.laundrygo.model.RescheduleLog;
import com.laundrygo.model.ServiceCode;
import com.laundrygo.model.ServiceType;
import com.laundrygo.repository.CustomerRepository;
import com.laundrygo.repository.LaundryOrderRepository;
import com.laundrygo.repository.RescheduleLogRepository;
import com.laundrygo.repository.ServiceTypeRepository;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {
  public static final int MIN_WEIGHT_KG = 1;
  public static final int MAX_WEIGHT_KG = 20;

  /** Mục 4.2 — dời lịch: tối đa 2 lần dời, mỗi lần dời tối đa 5 ngày. */
  public static final int MAX_RESCHEDULE_COUNT = 2;
  public static final int MAX_MOVED_DAYS = 5;
  /**
   * Ngày đầu tiên của lần dời tính phí thấp, các ngày tiếp theo tính phí cao hơn.
   */
  public static final int LOW_FEE_DAYS = 1;
  public static final int LOW_DAILY_HOLDING_FEE = 6000;
  public static final int HIGH_DAILY_HOLDING_FEE = 9000;

  /**
   * Mục 4.3 — lấy đồ: phí lưu kho ngày trễ đầu 6.000, các ngày sau 9.000, tối đa
   * bằng tiền giặt.
   */
  public static final int STORAGE_FIRST_DAY_FEE = 6000;
  public static final int STORAGE_NEXT_DAY_FEE = 9000;
  /** 1 điểm cho mỗi 10.000 VND tiền giặt, chỉ khi lấy không trễ. */
  public static final int POINT_UNIT_VND = 10000;

  private final LaundryOrderRepository orderRepository;
  private final CustomerRepository customerRepository;
  private final ServiceTypeRepository serviceTypeRepository;
  private final RescheduleLogRepository rescheduleLogRepository;
  private final String configuredToday;

  public OrderService(
      LaundryOrderRepository orderRepository,
      CustomerRepository customerRepository,
      ServiceTypeRepository serviceTypeRepository,
      RescheduleLogRepository rescheduleLogRepository,
      @Value("${laundrygo.today:2026-12-22}") String configuredToday) {
    this.orderRepository = orderRepository;
    this.customerRepository = customerRepository;
    this.serviceTypeRepository = serviceTypeRepository;
    this.rescheduleLogRepository = rescheduleLogRepository;
    this.configuredToday = configuredToday;
  }

  public LocalDate getToday() {
    return LocalDate.parse(configuredToday);
  }

  public LocalDate parseStrictDate(String rawDate, String fieldName) {
    if (rawDate == null || !rawDate.matches("^\\d{4}-\\d{2}-\\d{2}$")) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " must be a valid YYYY-MM-DD date");
    }
    try {
      return LocalDate.parse(rawDate);
    } catch (DateTimeParseException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, fieldName + " is not a valid calendar date");
    }
  }

  public List<ServiceType> listServiceTypes() {
    return serviceTypeRepository.findAllByOrderByIdAsc();
  }

  public List<Customer> listCustomers() {
    return customerRepository.findAllByOrderByIdAsc();
  }

  public List<LaundryOrder> listOrders(String statusFilter, String serviceTypeFilter, String washDateFilter) {
    List<LaundryOrder> orders = orderRepository.findAllByOrderByIdAsc();

    if (statusFilter != null && !statusFilter.isEmpty()) {
      final OrderStatus targetStatus;
      try {
        targetStatus = OrderStatus.valueOf(statusFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "status must be one of RECEIVED, READY, PICKED_UP, CANCELLED");
      }
      orders = orders.stream().filter(o -> o.getStatus() == targetStatus).toList();
    }

    if (serviceTypeFilter != null && !serviceTypeFilter.isEmpty()) {
      final ServiceCode targetCode;
      try {
        targetCode = ServiceCode.valueOf(serviceTypeFilter);
      } catch (IllegalArgumentException ex) {
        throw new ApiException(HttpStatus.BAD_REQUEST, "serviceType must be WASH_FOLD, DRY_CLEAN or BEDDING");
      }
      orders = orders.stream().filter(o -> o.getServiceType().getCode() == targetCode).toList();
    }

    if (washDateFilter != null && !washDateFilter.isEmpty()) {
      final LocalDate targetDate = parseStrictDate(washDateFilter, "washDate");
      orders = orders.stream().filter(o -> o.getWashDate().equals(targetDate)).toList();
    }

    return orders;
  }

  /**
   * "Giặt xong" (mark ready): only a RECEIVED order whose washDate has already
   * arrived
   * (washDate <= today) can be marked. Sets pickupDeadline = washDate + 2 days.
   */
  public LaundryOrder markReady(Long id) {
    LaundryOrder order = findOrder(id);

    if (order.getStatus() != OrderStatus.RECEIVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only a RECEIVED order can be marked as ready");
    }
    if (order.getWashDate().isAfter(getToday())) {
      throw new ApiException(HttpStatus.CONFLICT, "Wash date has not arrived yet");
    }

    order.setStatus(OrderStatus.READY);
    order.setPickupDeadline(order.getWashDate().plusDays(2));
    return orderRepository.save(order);
  }

  private LaundryOrder findOrder(Long orderId) {
    return orderRepository.findById(orderId)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Order not found"));
  }

  public List<RescheduleLog> getOrderHistory(Long orderId) {
    findOrder(orderId); // 404 if the order itself doesn't exist
    return rescheduleLogRepository.findByOrderIdOrderByIdAsc(orderId);
  }

  /**
   * Mục 4.2 — dời lịch. Thứ tự kiểm tra: đơn tồn tại (404) → trạng thái và ngày
   * giặt cũ
   * hợp lệ để dời (409) → ngày mới hợp lệ (400) → giới hạn số lần / sức chứa
   * (409).
   */
  @Transactional
  public LaundryOrder rescheduleOrder(Long orderId, String rawNewWashDate) {
    LaundryOrder order = findOrder(orderId);

    if (order.getStatus() != OrderStatus.RECEIVED) {
      throw new ApiException(HttpStatus.CONFLICT, "Only a RECEIVED order can be rescheduled");
    }
    LocalDate today = getToday();
    LocalDate oldWashDate = order.getWashDate();
    if (!oldWashDate.isAfter(today)) {
      throw new ApiException(HttpStatus.CONFLICT, "Wash date is today or has already passed; it cannot be moved");
    }
    if (order.getRescheduleCount() >= MAX_RESCHEDULE_COUNT) {
      throw new ApiException(HttpStatus.CONFLICT,
          "This order has already been rescheduled the maximum of " + MAX_RESCHEDULE_COUNT + " times");
    }

    LocalDate newWashDate = parseStrictDate(rawNewWashDate, "newWashDate");
    if (!newWashDate.isAfter(oldWashDate)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "newWashDate must be after the current washDate");
    }
    int movedDays = (int) ChronoUnit.DAYS.between(oldWashDate, newWashDate);
    if (movedDays > MAX_MOVED_DAYS) {
      throw new ApiException(HttpStatus.BAD_REQUEST,
          "A single reschedule can move the wash date by at most " + MAX_MOVED_DAYS + " days");
    }

    if (exceedsCapacity(order.getServiceType(), newWashDate, order.getWeightKg(), order.getId())) {
      throw new ApiException(HttpStatus.CONFLICT, "Daily machine capacity of this service is full on the new day");
    }

    int fee = LOW_DAILY_HOLDING_FEE * movedDays;
    if (movedDays > LOW_FEE_DAYS) {
      fee += HIGH_DAILY_HOLDING_FEE * (movedDays - LOW_FEE_DAYS);
    }

    order.setWashDate(newWashDate);
    order.setRescheduleCount(order.getRescheduleCount() + 1);
    order.setRescheduleFee(order.getRescheduleFee() + fee);
    LaundryOrder saved = orderRepository.save(order);

    RescheduleLog log = new RescheduleLog();
    log.setOrderId(orderId);
    log.setOldWashDate(oldWashDate);
    log.setNewWashDate(newWashDate);
    log.setMovedDays(movedDays);
    log.setFee(fee);
    log.setCreatedAt(today);
    rescheduleLogRepository.save(log);

    return saved;
  }

  /**
   * Mục 4.3 — lấy đồ. Thứ tự: đơn tồn tại (404) → phải là READY (409) → body hợp
   * lệ (400)
   * → thất lạc một phần (409, không ghi gì). Xem docs/spec-4.3-pickup-report.md.
   */
  @Transactional
  public LaundryOrder pickupOrder(Long orderId, PickupOrderRequest request) {
    LaundryOrder order = findOrder(orderId);

    if (order.getStatus() != OrderStatus.READY) {
      throw new ApiException(HttpStatus.CONFLICT, "Only a READY order can be picked up");
    }

    String rawMethod = request != null ? request.getPaymentMethod() : null;
    if (rawMethod == null || rawMethod.isBlank()) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "paymentMethod is required (CASH, CARD, TRANSFER or E_WALLET)");
    }
    final PaymentMethod method;
    try {
      method = PaymentMethod.valueOf(rawMethod);
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "paymentMethod must be CASH, CARD, TRANSFER or E_WALLET");
    }

    Integer lostKg = request.getLostWeightKg();
    if (lostKg != null && (lostKg < 0 || lostKg >= order.getWeightKg())) {
      throw new ApiException(HttpStatus.BAD_REQUEST,
          "lostWeightKg must be a whole number from 0 to " + (order.getWeightKg() - 1));
    }
    if (lostKg != null && lostKg > 0) {
      throw new ApiException(HttpStatus.CONFLICT,
          "Partial loss must be settled by staff first; the order stays READY and nothing was charged or awarded");
    }

    LocalDate today = getToday();
    LocalDate deadline = order.getPickupDeadline();
    long lateDays = deadline == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(deadline, today));

    int storageFee = 0;
    int points = 0;
    if (lateDays == 0) {
      points = order.getWashFee() / POINT_UNIT_VND;
    } else {
      long raw = STORAGE_FIRST_DAY_FEE + STORAGE_NEXT_DAY_FEE * (lateDays - 1);
      storageFee = (int) Math.min(raw, order.getWashFee());
    }

    order.setStatus(OrderStatus.PICKED_UP);
    order.setPickedUpDate(today);
    order.setPaymentMethod(method);
    order.setStorageFee(storageFee);
    order.setPointsEarned(points);
    if (points > 0) {
      Customer customer = order.getCustomer();
      customer.setPoints(customer.getPoints() + points);
      customerRepository.save(customer);
    }
    return orderRepository.save(order);
  }

  /** Mục 4.3 — báo cáo các đơn đã lấy trong [from, to] theo ngày lấy. */
  @Transactional(readOnly = true)
  public PickupReport pickupReport(String rawFrom, String rawTo) {
    LocalDate from = parseStrictDate(rawFrom, "from");
    LocalDate to = parseStrictDate(rawTo, "to");
    if (from.isAfter(to)) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "from must not be after to");
    }

    List<LaundryOrder> orders = orderRepository.findByStatusAndPickedUpDateBetweenOrderByIdAsc(OrderStatus.PICKED_UP,
        from, to);

    Map<Long, PickupReport.CustomerRow> rows = new TreeMap<>();
    int lateTotal = 0;
    long grandTotal = 0;
    for (LaundryOrder o : orders) {
      PickupReport.CustomerRow row = rows.computeIfAbsent(o.getCustomer().getId(), id -> {
        PickupReport.CustomerRow r = new PickupReport.CustomerRow();
        r.customerId = id;
        r.customerName = o.getCustomer().getName();
        return r;
      });
      boolean late = o.getPickupDeadline() != null && o.getPickedUpDate().isAfter(o.getPickupDeadline());
      long amount = (long) o.getWashFee() + o.getRescheduleFee() + o.getStorageFee();
      row.pickedUpCount++;
      if (late) {
        row.lateCount++;
        lateTotal++;
      }
      row.washFee += o.getWashFee();
      row.rescheduleFee += o.getRescheduleFee();
      row.storageFee += o.getStorageFee();
      row.totalAmount += amount;
      row.pointsEarned += o.getPointsEarned();
      grandTotal += amount;
    }
    return new PickupReport(from.toString(), to.toString(), orders.size(), lateTotal, grandTotal,
        new ArrayList<>(rows.values()));
  }

  /**
   * Kilograms already booked for one service type on one wash day. CANCELLED
   * orders do not use machines.
   */
  private int bookedKg(Long serviceTypeId, LocalDate washDate, Long ignoredOrderId) {
    return orderRepository.findByServiceTypeIdAndWashDateAndStatusNot(serviceTypeId, washDate, OrderStatus.CANCELLED)
        .stream()
        .filter(other -> !other.getId().equals(ignoredOrderId))
        .mapToInt(LaundryOrder::getWeightKg)
        .sum();
  }

  private boolean exceedsCapacity(ServiceType serviceType, LocalDate washDate, int weightKg, Long ignoredOrderId) {
    return bookedKg(serviceType.getId(), washDate, ignoredOrderId) + weightKg > serviceType.getDailyCapacityKg();
  }

  public LaundryOrder createOrder(CreateOrderRequest request) {
    if (request == null || request.getCustomerId() == null) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "customerId is required");
    }
    ServiceCode code;
    try {
      code = ServiceCode.valueOf(String.valueOf(request.getServiceType()));
    } catch (IllegalArgumentException ex) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "serviceType must be WASH_FOLD, DRY_CLEAN or BEDDING");
    }
    Integer weightKg = request.getWeightKg();
    if (weightKg == null || weightKg < MIN_WEIGHT_KG || weightKg > MAX_WEIGHT_KG) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "weightKg must be a whole number from 1 to 20");
    }
    LocalDate washDate = parseStrictDate(request.getWashDate(), "washDate");
    if (washDate.isBefore(getToday())) {
      throw new ApiException(HttpStatus.BAD_REQUEST, "washDate cannot be in the past");
    }
    Customer customer = customerRepository.findById(request.getCustomerId())
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Customer not found"));
    ServiceType serviceType = serviceTypeRepository.findByCode(code)
        .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "Service type not found"));
    if (exceedsCapacity(serviceType, washDate, weightKg, -1L)) {
      throw new ApiException(HttpStatus.CONFLICT, "Daily machine capacity of this service is full on that day");
    }

    LaundryOrder order = new LaundryOrder();
    order.setCustomer(customer);
    order.setServiceType(serviceType);
    order.setWeightKg(weightKg);
    order.setWashDate(washDate);
    order.setWashFee(weightKg * serviceType.getPricePerKg());
    order.setStatus(OrderStatus.RECEIVED);
    return orderRepository.save(order);
  }
}