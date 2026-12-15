package com.aerospace.inventory_service.mapper;

import com.aerospace.inventory_service.dto.PartRequestDTO;
import com.aerospace.inventory_service.dto.PartResponseDTO;
import com.aerospace.inventory_service.entity.Part;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PartMapperRevisionTest {

    private final PartMapper mapper = new PartMapper();

    @Test
    void toEntity_normalizesRevisionAndMapsEngineeringFields() {
        PartRequestDTO dto = new PartRequestDTO();
        dto.setName("Wing Rib");
        dto.setSerialNumber("PN-WR-001");
        dto.setRevision(" b ");
        dto.setDrawingNumber("DWG-737-100");
        dto.setSpecification("AMS 4027");
        dto.setEffectivityFromDate(LocalDate.of(2026, 12, 1));
        dto.setEffectivitySerialFrom("SN-001");
        dto.setEffectivitySerialTo("SN-250");

        Part entity = mapper.toEntity(dto);
        assertEquals("B", entity.getRevision());
        assertEquals("DWG-737-100", entity.getDrawingNumber());
        assertEquals("AMS 4027", entity.getSpecification());
        assertEquals(LocalDate.of(2026, 12, 1), entity.getEffectivityFromDate());
        assertEquals("SN-001", entity.getEffectivitySerialFrom());
        assertEquals("SN-250", entity.getEffectivitySerialTo());

        PartResponseDTO response = mapper.toDTO(entity);
        assertEquals("B", response.getRevision());
        assertEquals("DWG-737-100", response.getDrawingNumber());
        assertEquals("AMS 4027", response.getSpecification());
        assertEquals(LocalDate.of(2026, 12, 1), response.getEffectivityFromDate());
        assertEquals("SN-001", response.getEffectivitySerialFrom());
        assertEquals("SN-250", response.getEffectivitySerialTo());
    }

    @Test
    void toDTO_defaultsBlankRevisionToA() {
        Part part = Part.builder().id(1L).name("Bracket").skuCode("BRK-1").revision(null).build();
        assertEquals("A", mapper.toDTO(part).getRevision());
    }
}
