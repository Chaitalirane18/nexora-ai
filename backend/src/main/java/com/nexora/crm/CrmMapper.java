package com.nexora.crm;

import com.nexora.crm.CrmDtos.*;

final class CrmMapper {
    private CrmMapper() {}

    static CustomerResponse toResponse(Customer c) {
        return new CustomerResponse(c.getId(), c.getName(), c.getEmail(), c.getPhone(), c.getCompany(), c.getAddress(), c.getStatus(), c.getCreatedAt());
    }

    static void apply(Customer c, CustomerRequest r) {
        c.setName(r.name()); c.setEmail(r.email()); c.setPhone(r.phone());
        c.setCompany(r.company()); c.setAddress(r.address()); c.setStatus(r.status());
    }

    static SupplierResponse toResponse(Supplier s) {
        return new SupplierResponse(s.getId(), s.getName(), s.getEmail(), s.getPhone(), s.getContactPerson(), s.getAddress(), s.getStatus(), s.getCreatedAt());
    }

    static void apply(Supplier s, SupplierRequest r) {
        s.setName(r.name()); s.setEmail(r.email()); s.setPhone(r.phone());
        s.setContactPerson(r.contactPerson()); s.setAddress(r.address()); s.setStatus(r.status());
    }
}
