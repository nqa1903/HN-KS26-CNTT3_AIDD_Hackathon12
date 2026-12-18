package com.laundrygo.dto;

import java.util.List;

public class PickupReport {
    public static class CustomerRow {
        public Long customerId;
        public String customerName;
        public int pickedUpCount;
        public int lateCount;
        public long washFee;
        public long rescheduleFee;
        public long storageFee;
        public long totalAmount;
        public int pointsEarned;

        public Long getCustomerId() {
            return customerId;
        }

        public String getCustomerName() {
            return customerName;
        }

        public int getPickedUpCount() {
            return pickedUpCount;
        }

        public int getLateCount() {
            return lateCount;
        }

        public long getWashFee() {
            return washFee;
        }

        public long getRescheduleFee() {
            return rescheduleFee;
        }

        public long getStorageFee() {
            return storageFee;
        }

        public long getTotalAmount() {
            return totalAmount;
        }

        public int getPointsEarned() {
            return pointsEarned;
        }
    }

    private final String from;
    private final String to;
    private final int pickedUpCount;
    private final int lateCount;
    private final long totalAmount;
    private final List<CustomerRow> customers;

    public PickupReport(String from, String to, int pickedUpCount, int lateCount, long totalAmount,
            List<CustomerRow> customers) {
        this.from = from;
        this.to = to;
        this.pickedUpCount = pickedUpCount;
        this.lateCount = lateCount;
        this.totalAmount = totalAmount;
        this.customers = customers;
    }

    public String getFrom() {
        return from;
    }

    public String getTo() {
        return to;
    }

    public int getPickedUpCount() {
        return pickedUpCount;
    }

    public int getLateCount() {
        return lateCount;
    }

    public long getTotalAmount() {
        return totalAmount;
    }

    public List<CustomerRow> getCustomers() {
        return customers;
    }
}