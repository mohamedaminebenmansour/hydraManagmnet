package tn.hydra.stock;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tn.hydra.audit.EventLogService;
import tn.hydra.common.BusinessRuleException;
import tn.hydra.exception.BadRequestException;
import tn.hydra.exception.ResourceNotFoundException;
import tn.hydra.stock.StockService.AliasResponse;
import tn.hydra.stock.StockService.CreateAliasRequest;
import tn.hydra.stock.StockService.CreateItemRequest;
import tn.hydra.stock.StockService.CreateLocationRequest;
import tn.hydra.stock.StockService.ItemResponse;
import tn.hydra.stock.StockService.LocationResponse;
import tn.hydra.stock.domain.ItemAlias;
import tn.hydra.stock.domain.StockItem;
import tn.hydra.stock.domain.StockLocation;
import tn.hydra.stock.domain.StockLocationType;
import tn.hydra.stock.repository.ItemAliasRepository;
import tn.hydra.stock.repository.StockItemRepository;
import tn.hydra.stock.repository.StockLocationRepository;
import tn.hydra.security.FolderAccessService;
import tn.hydra.user.AppUser;
import tn.hydra.user.AppUserRepository;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** What the store knows before a move: the articles, their other names and the places. The moves are in {@link StockService}. */
@Service
public class StockCatalog extends StockAccess {

    private final ItemAliasRepository aliases;

    public StockCatalog(JdbcTemplate jdbc, AppUserRepository users, EventLogService audit,
                        StockItemRepository items, ItemAliasRepository aliases, StockLocationRepository locations, FolderAccessService folders) {
        super(jdbc, users, audit, items, locations, folders);
        this.aliases = aliases;
    }

    // ══════════════════════════════════════════════════════════════
    //  ITEMS
    // ══════════════════════════════════════════════════════════════

    public List<ItemResponse> listItems(Authentication auth, boolean includeInactive, String q) {
        AppUser me = currentUser(auth);
        if (!writesPurchases(auth)) requirePermission(auth, "STOCK_VIEW", "list-items");
        List<StockItem> rows;
        if (q != null && !q.isBlank()) {
            rows = items.searchActiveByName(me.getOrgId(), q.trim());
            // Alias match: an alias hit maps to its item (dedup by id).
            String like = "%" + q.trim().toLowerCase() + "%";
            List<UUID> aliasItemIds = jdbc.queryForList("""
                    select item_id from item_alias where org_id = ? and lower(alias) like ? union select item_id from item_old_code where org_id = ? and lower(code) like ?
                    union select id from stock_item where org_id = ? and lower(code) like ? union select item_id from supplier_item_name where org_id = ? and name_key like ?
                    """, UUID.class, me.getOrgId(), like, me.getOrgId(), like, me.getOrgId(), like, me.getOrgId(), like);
            for (UUID aid : aliasItemIds) {
                items.findByIdAndOrgId(aid, me.getOrgId())
                        .filter(i -> i.isActive() || includeInactive)
                        .ifPresent(i -> { if (!containsId(rows, i.getId())) rows.add(i); });
            }
        } else if (includeInactive) {
            rows = items.findActiveByOrgId(me.getOrgId()); // repo sorted; inactive appended below
            jdbc.queryForList("select id from stock_item where org_id = ? and active = false", UUID.class, me.getOrgId())
                    .forEach(id -> items.findByIdAndOrgId(id, me.getOrgId()).ifPresent(rows::add));
        } else {
            rows = items.findActiveByOrgId(me.getOrgId());
        }
        return rows.stream().map(StockCatalog::toItemResponse).toList();
    }

    private static boolean containsId(List<StockItem> list, UUID id) { return list.stream().anyMatch(i -> i.getId().equals(id)); }

    @Transactional
    public ItemResponse createItem(Authentication auth, CreateItemRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "ITEM_WRITE", "create-item");
        if (req.name() == null || req.name().isBlank()) {
            throw new BadRequestException("INVALID_NAME", "Le nom de l'article est requis");
        }
        if (req.code() != null && !req.code().isBlank()
                && items.findByOrgIdAndCodeIgnoreCase(me.getOrgId(), req.code().trim()).isPresent()) {
            throw new BusinessRuleException("ITEM_CODE_EXISTS",
                    "Un article avec ce code existe déjà: " + req.code());
        }
        if (req.code() != null && !req.code().isBlank()
                && !jdbc.queryForList("select 1 from item_old_code where org_id = ? and lower(code) = lower(?)", me.getOrgId(), req.code().trim()).isEmpty()) {
            throw new BusinessRuleException("ITEM_CODE_EXISTS", "Ce code a déjà été celui d'un autre article : " + req.code().trim());
        }
        StockItem item = new StockItem();
        item.setOrgId(me.getOrgId());
        item.setCode(req.code() != null && !req.code().isBlank() ? req.code().trim() : null);
        item.setName(req.name().trim());
        item.setUom(req.uom() != null && !req.uom().isBlank() ? req.uom().trim() : "U");
        item.setActive(true);
        item.markNew();
        items.save(item);
        audit.log("STOCK_ITEM_CREATED", "stock_item", item.getId(),
                "{\"name\":\"" + esc(item.getName()) + "\",\"code\":" + jsonOrNull(item.getCode()) + "}");
        return toItemResponse(item);
    }

    // ── aliases ─────────────────────────────────────────────────────────

    public List<AliasResponse> listAliases(Authentication auth, UUID itemId) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "STOCK_VIEW", "list-aliases");
        itemOrNotFound(me.getOrgId(), itemId);
        return aliases.findByItemIdAndOrgId(itemId, me.getOrgId()).stream()
                .map(StockCatalog::toAliasResponse).toList();
    }

    @Transactional
    public AliasResponse createAlias(Authentication auth, UUID itemId, CreateAliasRequest req) {
        AppUser me = currentUser(auth);
        if (!hasPermission(auth, "ITEM_WRITE")) requirePermission(auth, "STOCK_ADMIN", "create-alias");
        itemOrNotFound(me.getOrgId(), itemId);
        if (req.alias() == null || req.alias().isBlank()) {
            throw new BadRequestException("INVALID_ALIAS", "L'alias est requis");
        }
        String alias = req.alias().trim();
        if (aliases.findByOrgIdAndAliasIgnoreCase(me.getOrgId(), alias).isPresent()) {
            throw new BusinessRuleException("ALIAS_EXISTS", "Cet alias existe déjà: " + alias);
        }
        ItemAlias a = new ItemAlias();
        a.setOrgId(me.getOrgId());
        a.setItemId(itemId);
        a.setAlias(alias);
        a.setCreatedBy(me.getId());
        a.setCreatedAt(java.time.Instant.now());
        a.markNew();
        aliases.save(a);
        audit.log("STOCK_ITEM_ALIAS_CREATED", "stock_item", itemId,
                "{\"alias\":\"" + esc(alias) + "\"}");
        return toAliasResponse(a);
    }

    @Transactional
    public void deleteAlias(Authentication auth, UUID itemId, UUID aliasId) {
        AppUser me = currentUser(auth);
        if (!hasPermission(auth, "ITEM_WRITE")) requirePermission(auth, "STOCK_ADMIN", "delete-alias");
        itemOrNotFound(me.getOrgId(), itemId);
        ItemAlias a = aliases.findById(aliasId)
                .filter(x -> x.getOrgId().equals(me.getOrgId()) && x.getItemId().equals(itemId))
                .orElseThrow(() -> new ResourceNotFoundException("ALIAS_NOT_FOUND", "Alias introuvable"));
        aliases.delete(a);
        audit.log("STOCK_ITEM_ALIAS_DELETED", "stock_item", itemId,
                "{\"alias\":\"" + esc(a.getAlias()) + "\"}");
    }

    // ══════════════════════════════════════════════════════════════
    //  LOCATIONS
    // ══════════════════════════════════════════════════════════════

    /**
     * Locations visible to the caller.
     *   owner            → all active org locations (+ inactive when flagged)
     *   projectId filter → owner: that project's sites + CENTRAL;
     *                      member: same, but 404-style empty when not a member.
     *   member (no proj) → CENTRAL (org policy) + SITE locations of their projects.
     */
    public List<LocationResponse> listLocations(Authentication auth, UUID projectId, boolean includeInactive) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "STOCK_VIEW", "list-locations");
        List<StockLocation> result = new ArrayList<>();

        if (Boolean.TRUE.equals(me.getIsOwner())) {
            if (projectId != null) {
                requireProjectVisible(me, projectId);
                result.addAll(locations.findSiteByProjectId(me.getOrgId(), projectId));
                locations.findCentralByOrgId(me.getOrgId()).ifPresent(result::add);
            } else {
                result.addAll(locations.findActiveByOrgId(me.getOrgId()));
                if (includeInactive) {
                    jdbc.queryForList(
                            "select id from stock_location where org_id = ? and active = false and type <> 'HOLDER'",
                            UUID.class, me.getOrgId())
                            .forEach(id -> locations.findByIdAndOrgId(id, me.getOrgId()).ifPresent(result::add));
                }
            }
            return result.stream().map(this::toLocationResponse).toList();
        }

        // Non-owner
        List<UUID> myProjects = myProjectIds(me);
        if (projectId != null) {
            if (!myProjects.contains(projectId)) {
                // IDOR-safe: no leak — answer as if the project has no stock locations.
                requireProjectVisible(me, projectId); // throws FORBIDDEN for non-members with context
            }
            result.addAll(locations.findSiteByProjectId(me.getOrgId(), projectId));
        } else {
            if (!myProjects.isEmpty()) {
                result.addAll(locations.findSiteForProjects(me.getOrgId(), myProjects));
            }
        }
        // CENTRAL policy: visible to any member of any project in the org.
        if (projectId == null && isMemberOfAnyProject(me.getId(), me.getOrgId())) {
            locations.findCentralByOrgId(me.getOrgId()).ifPresent(result::add);
        } else if (projectId != null) {
            // Explicit CENTRAL included when filtering by a project of mine
            // (movement CENTRAL↔SITE needs both ends visible).
            locations.findCentralByOrgId(me.getOrgId()).ifPresent(result::add);
        }
        return result.stream().map(this::toLocationResponse).toList();
    }

    @Transactional
    public LocationResponse createLocation(Authentication auth, CreateLocationRequest req) {
        AppUser me = currentUser(auth);
        requirePermission(auth, "STOCK_ADMIN", "create-location");
        if (req.name() == null || req.name().isBlank()) {
            throw new BadRequestException("INVALID_NAME", "Le nom de l'emplacement est requis");
        }
        String type = req.type() == null ? "" : req.type().trim().toUpperCase();

        if ("CENTRAL".equals(type)) {
            if (req.projectId() != null) {
                throw new BadRequestException("CENTRAL_NO_PROJECT",
                        "Un dépôt central n'est pas rattaché à un projet");
            }
            if (locations.findCentralByOrgId(me.getOrgId()).isPresent()) {
                throw new BusinessRuleException("CENTRAL_EXISTS",
                        "Un dépôt central actif existe déjà pour cette organisation");
            }
        } else if ("SITE".equals(type)) {
            if (req.projectId() == null) {
                throw new BadRequestException("SITE_REQUIRES_PROJECT",
                        "Un emplacement SITE doit être rattaché à un projet");
            }
            Integer cnt = jdbc.queryForObject(
                    "select count(*) from project where id = ? and org_id = ?",
                    Integer.class, req.projectId(), me.getOrgId());
            if (cnt == null || cnt == 0) {
                throw new ResourceNotFoundException("PROJECT_NOT_FOUND",
                        "Projet introuvable dans cette organisation");
            }
        } else {
            throw new BadRequestException("INVALID_TYPE", "type doit être CENTRAL ou SITE");
        }

        StockLocation loc = new StockLocation();
        loc.setOrgId(me.getOrgId());
        loc.setType("CENTRAL".equals(type) ? StockLocationType.CENTRAL : StockLocationType.SITE);
        loc.setProjectId(req.projectId());
        loc.setCode(req.code() != null && !req.code().isBlank() ? req.code().trim() : null);
        loc.setName(req.name().trim());
        loc.setActive(true);
        loc.setCreatedBy(me.getId());
        loc.setCreatedAt(java.time.Instant.now());
        loc.markNew();
        locations.save(loc);
        audit.log("STOCK_LOCATION_CREATED", "stock_location", loc.getId(),
                "{\"type\":\"" + loc.getType() + "\",\"name\":\"" + esc(loc.getName())
                        + "\",\"projectId\":" + (loc.getProjectId() == null ? "null" : "\"" + loc.getProjectId() + "\"") + "}");
        return toLocationResponse(loc, null);
    }

    private static ItemResponse toItemResponse(StockItem i) {
        return new ItemResponse(i.getId(), i.getOrgId(), i.getCode(), i.getName(),
                i.getUom(), i.isActive(), i.getCreatedAt());
    }

    private static AliasResponse toAliasResponse(ItemAlias a) {
        return new AliasResponse(a.getId(), a.getItemId(), a.getAlias(), a.getCreatedAt());
    }

    private LocationResponse toLocationResponse(StockLocation l) {
        String projectName = null;
        if (l.getProjectId() != null) {
            List<String> names = jdbc.queryForList(
                    "select name from project where id = ?", String.class, l.getProjectId());
            projectName = names.isEmpty() ? null : names.get(0);
        }
        return toLocationResponse(l, projectName);
    }

    private static LocationResponse toLocationResponse(StockLocation l, String projectName) {
        return new LocationResponse(l.getId(), l.getOrgId(), l.getType().name(), l.getProjectId(),
                projectName, l.getCode(), l.getName(), l.isActive());
    }
}
