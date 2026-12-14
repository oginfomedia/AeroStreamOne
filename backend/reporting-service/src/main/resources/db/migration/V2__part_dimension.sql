-- Part dimension for the reporting star schema (PartDimension entity).
CREATE TABLE IF NOT EXISTS part_dimension (
    part_id      bigint PRIMARY KEY,
    part_name    varchar(255),
    sku_code     varchar(100),
    uom          varchar(20),
    unit_price   double precision,
    last_updated timestamp(6) without time zone
);
