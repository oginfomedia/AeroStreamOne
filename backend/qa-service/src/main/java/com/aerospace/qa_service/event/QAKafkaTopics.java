package com.aerospace.qa_service.event;

public class QAKafkaTopics {

    // Topics this service PUBLISHES to
    // inventory-service InventoryConsumer listens on this topic
    public static final String COMPLIANCE_QA_RESULT = "compliance.qa.result";
    public static final String COMPLIANCE_FAI_COMPLETED = "compliance.fai.completed";

    // Topics this service CONSUMES from
    // inventory-service publishes this for every real receipt (GRN lot or production output).
    // Was wrongly "inventory.created" (the part-master-created topic).
    public static final String INVENTORY_STOCK_RECEIVED = "stock-received-events";

    // Calibration due/overdue alert — published by CalibrationDueScheduler,
    // consumed by notification-service
    public static final String CALIBRATION_DUE = "qa.calibration.due";

    // Gauge failed calibration — lots measured with it are suspect; consumed by inventory-service.
    public static final String CALIBRATION_OOT = "qa.calibration.oot";
}