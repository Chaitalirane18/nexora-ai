package com.nexora.catalog;

import com.nexora.catalog.CatalogDtos.*;
import com.nexora.common.*;
import com.nexora.crm.SupplierRepository;
import jakarta.persistence.criteria.Predicate;
import java.time.Instant;
import java.util.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CatalogService {
    private final ProductRepository products;
    private final CategoryRepository categories;
    private final WarehouseRepository warehouses;
    private final SupplierRepository suppliers;
    private final NamedParameterJdbcTemplate jdbc;
    private final AuditService audit;

    @Transactional(readOnly = true)
    public PageResponse<ProductResponse> list(String q, UUID categoryId, Pageable pageable) {
        Specification<Product> spec = (root, query, cb) -> {
            List<Predicate> ps = new ArrayList<>();
            ps.add(cb.isNull(root.get("deletedAt")));
            if (categoryId != null) ps.add(cb.equal(root.get("category").get("id"), categoryId));
            if (q != null && !q.isBlank()) {
                String like = SqlPages.like(q.toLowerCase(Locale.ROOT));
                ps.add(cb.or(cb.like(cb.lower(root.get("name")), like, '\\'), cb.like(cb.lower(root.get("sku")), like, '\\')));
            }
            return cb.and(ps.toArray(Predicate[]::new));
        };
        Page<Product> page = products.findAll(spec, pageable);
        Map<UUID, Long> stock = stockFor(page.getContent().stream().map(Product::getId).toList());
        return PageResponse.of(page, p -> toResponse(p, stock.getOrDefault(p.getId(), 0L)));
    }

    private Map<UUID, Long> stockFor(List<UUID> ids) {
        Map<UUID, Long> out = new HashMap<>();
        if (ids.isEmpty()) return out;
        jdbc.query("SELECT product_id, sum(quantity) FROM inventory WHERE organization_id = :org AND product_id IN (:ids) GROUP BY product_id",
                Map.of("org", TenantContext.orgId(), "ids", ids), rs -> { out.put(rs.getObject(1, UUID.class), rs.getLong(2)); });
        return out;
    }

    private ProductResponse toResponse(Product p, long stock) {
        var c = p.getCategory();
        var s = p.getSupplier();
        return new ProductResponse(p.getId(), p.getSku(), p.getName(), p.getDescription(), c == null ? null : c.getId(), c == null ? null : c.getName(),
                s == null ? null : s.getId(), s == null ? null : s.getName(), p.getCostPrice(), p.getSalePrice(), p.getMinStock(), stock);
    }

    private Product product(UUID id) {
        return products.findByIdAndDeletedAtIsNull(id).orElseThrow(() -> ApiException.notFound("Product"));
    }

    @Transactional(readOnly = true)
    public ProductResponse get(UUID id) {
        return toResponse(product(id), stockFor(List.of(id)).getOrDefault(id, 0L));
    }

    @Transactional
    public ProductResponse save(UUID id, ProductRequest r) {
        Product p = id == null ? new Product() : product(id);
        p.setSku(r.sku().trim());
        p.setName(r.name());
        p.setDescription(r.description());
        p.setCostPrice(r.costPrice());
        p.setSalePrice(r.salePrice());
        p.setMinStock(r.minStock());
        p.setCategory(r.categoryId() == null ? null : categories.findById(r.categoryId()).orElseThrow(() -> ApiException.notFound("Category")));
        p.setSupplier(r.supplierId() == null ? null : suppliers.findByIdAndDeletedAtIsNull(r.supplierId()).orElseThrow(() -> ApiException.notFound("Supplier")));
        p = products.saveAndFlush(p);
        audit.log(id == null ? "PRODUCT_CREATED" : "PRODUCT_UPDATED", "Product", p.getId(), p.getSku());
        return toResponse(p, stockFor(List.of(p.getId())).getOrDefault(p.getId(), 0L));
    }

    @Transactional
    public void delete(UUID id) {
        Product p = product(id);
        p.setDeletedAt(Instant.now());
        audit.log("PRODUCT_DELETED", "Product", id, p.getSku());
    }

    public List<CategoryResponse> categories() {
        return categories.findAll(Sort.by("name")).stream().map(c -> new CategoryResponse(c.getId(), c.getName(), c.getDescription())).toList();
    }

    @Transactional
    public CategoryResponse saveCategory(UUID id, CategoryRequest r) {
        Category c = id == null ? new Category() : categories.findById(id).orElseThrow(() -> ApiException.notFound("Category"));
        c.setName(r.name());
        c.setDescription(r.description());
        c = categories.saveAndFlush(c);
        return new CategoryResponse(c.getId(), c.getName(), c.getDescription());
    }

    @Transactional
    public void deleteCategory(UUID id) {
        categories.delete(categories.findById(id).orElseThrow(() -> ApiException.notFound("Category")));
        categories.flush();
    }

    public List<WarehouseResponse> warehouses() {
        return warehouses.findAll(Sort.by("name")).stream().map(w -> new WarehouseResponse(w.getId(), w.getName(), w.getLocation())).toList();
    }

    @Transactional
    public WarehouseResponse saveWarehouse(UUID id, WarehouseRequest r) {
        Warehouse w = id == null ? new Warehouse() : warehouses.findById(id).orElseThrow(() -> ApiException.notFound("Warehouse"));
        w.setName(r.name());
        w.setLocation(r.location());
        w = warehouses.saveAndFlush(w);
        return new WarehouseResponse(w.getId(), w.getName(), w.getLocation());
    }

    @Transactional
    public void deleteWarehouse(UUID id) {
        warehouses.delete(warehouses.findById(id).orElseThrow(() -> ApiException.notFound("Warehouse")));
        warehouses.flush();
    }
}
