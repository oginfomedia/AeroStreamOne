package com.aerospace.procurement_service.mapper;

import com.aerospace.procurement_service.dto.SupplierRequest;
import com.aerospace.procurement_service.entity.Supplier;
import org.springframework.stereotype.Component;

@Component
public class SupplierMapper {

    public Supplier toEntity(SupplierRequest dto) {
        if (dto == null) return null;

        return Supplier.builder()
                .name(dto.getName())
                .vendorCode(dto.getVendorCode())
                .contactPerson(dto.getContactPerson())
                .email(dto.getEmail())
                .phone(dto.getPhone())
                .address(dto.getAddress())
                .city(dto.getCity())
                .state(dto.getState())
                .stateCode(dto.getStateCode())
                .pincode(dto.getPincode())
                .country(dto.getCountry())
                .gstin(dto.getGstin())
                .pan(dto.getPan())
                .gstinRegType(dto.getGstinRegType())
                .certificationStatus(dto.getCertificationStatus())
                .rating(dto.getRating())
                .certificateNumber(dto.getCertificateNumber())
                .certifyingBody(dto.getCertifyingBody())
                .certificationExpiryDate(dto.getCertificationExpiryDate())
                .cageCode(dto.getCageCode())
                .iso9001Status(dto.getIso9001Status())
                .iso9001ExpiryDate(dto.getIso9001ExpiryDate())
                .nadcapStatus(dto.getNadcapStatus())
                .nadcapCertificateNumber(dto.getNadcapCertificateNumber())
                .nadcapScope(dto.getNadcapScope())
                .nadcapExpiryDate(dto.getNadcapExpiryDate())
                .itarRegistered(Boolean.TRUE.equals(dto.getItarRegistered()))
                .itarRegistrationExpiry(dto.getItarRegistrationExpiry())
                .build();
    }

    // Applies request fields onto an existing entity in place (used by update)
    public void updateEntity(Supplier supplier, SupplierRequest dto) {
        supplier.setName(dto.getName());
        supplier.setVendorCode(dto.getVendorCode());
        supplier.setContactPerson(dto.getContactPerson());
        supplier.setEmail(dto.getEmail());
        supplier.setPhone(dto.getPhone());
        supplier.setAddress(dto.getAddress());
        supplier.setCity(dto.getCity());
        supplier.setState(dto.getState());
        supplier.setStateCode(dto.getStateCode());
        supplier.setPincode(dto.getPincode());
        supplier.setCountry(dto.getCountry());
        supplier.setGstin(dto.getGstin());
        supplier.setPan(dto.getPan());
        supplier.setGstinRegType(dto.getGstinRegType());
        supplier.setCertificationStatus(dto.getCertificationStatus());
        supplier.setRating(dto.getRating());
        supplier.setCertificateNumber(dto.getCertificateNumber());
        supplier.setCertifyingBody(dto.getCertifyingBody());
        supplier.setCertificationExpiryDate(dto.getCertificationExpiryDate());
        supplier.setCageCode(dto.getCageCode());
        supplier.setIso9001Status(dto.getIso9001Status());
        supplier.setIso9001ExpiryDate(dto.getIso9001ExpiryDate());
        supplier.setNadcapStatus(dto.getNadcapStatus());
        supplier.setNadcapCertificateNumber(dto.getNadcapCertificateNumber());
        supplier.setNadcapScope(dto.getNadcapScope());
        supplier.setNadcapExpiryDate(dto.getNadcapExpiryDate());
        if (dto.getItarRegistered() != null) {
            supplier.setItarRegistered(dto.getItarRegistered());
        }
        supplier.setItarRegistrationExpiry(dto.getItarRegistrationExpiry());
    }
}
