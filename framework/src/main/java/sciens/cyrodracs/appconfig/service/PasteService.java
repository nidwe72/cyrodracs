package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import sciens.cyrodracs.appconfig.ConfigIssue;
import sciens.cyrodracs.appconfig.PastePlan;
import sciens.cyrodracs.appconfig.PastePlan.PasteLine;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectEntity;
import sciens.cyrodracs.appconfig.persistence.AppConfigObjectRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Copy and paste on the server (formDesigner.md DS4.12; FD20 A, FD61 B, FD65 A;
 * phase D4a, K2). The mutation {@code pasteConfigNodes} writes through
 * {@link AppConfigMutationService#pasteNodes}; the query {@code configPastePlan}
 * runs the same write inside a transaction that is rolled back and answers what
 * it would do, with the "please check" lines per pasted piece:
 * <ul>
 *   <li>{@code MATCHED} (yellow): a piece pasted into a form of another entity
 *       whose binding exists there by name ("matched by name (Tag → Contact):
 *       check that it means the same"), with the flags it brought;</li>
 *   <li>{@code MISSING} (red): the binding does not exist on the target entity;</li>
 *   <li>{@code LINK} (red): a Table's or inline forms' link does not point at the
 *       target entity;</li>
 *   <li>{@code TWIN} (red): another Input of the target form (or of the paste)
 *       edits the same value (DS4.20): the first one writes;</li>
 *   <li>{@code RULE} (yellow): a rule on a piece pasted into another entity's form;</li>
 *   <li>{@code FITS}: nothing to check.</li>
 * </ul>
 */
@Service
public class PasteService {

    private final AppConfigMutationService mutations;
    private final AppConfigChangeService changes;
    private final AppConfigObjectRepository objectRepo;
    private final DataBindingService bindings;
    private final TransactionTemplate rolledBack;

    public PasteService(AppConfigMutationService mutations, AppConfigChangeService changes,
                        AppConfigObjectRepository objectRepo, DataBindingService bindings,
                        PlatformTransactionManager transactions) {
        this.mutations = mutations;
        this.changes = changes;
        this.objectRepo = objectRepo;
        this.bindings = bindings;
        this.rolledBack = new TransactionTemplate(transactions);
    }

    /** The paste, written (part of the caller's change). */
    public void paste(List<Long> ids, Long parentId, String slot, Integer position) {
        mutations.pasteNodes(ids, parentId, slot, position);
    }

    /**
     * What {@link #paste} would do, nothing written: the paste and the change's
     * build check run in a transaction that is rolled back. A refusal by a
     * placement rule or a build issue is {@code allowed=false} with the same
     * words the mutation's error carries; a row that no longer exists is an error.
     */
    public PastePlan plan(List<Long> ids, Long parentId, String slot, Integer position) {
        return rolledBack.execute(status -> {
            status.setRollbackOnly();
            PastePlan[] plan = new PastePlan[1];
            try {
                changes.apply(() -> plan[0] = lines(mutations.pasteNodes(ids, parentId, slot, position)));
            } catch (AppConfigChangeService.ConfigChangeRejectedException e) {
                return PastePlan.refused(e.getIssues().stream().map(ConfigIssue::message)
                        .collect(Collectors.joining("; ")));
            }
            return plan[0];
        });
    }

    private PastePlan lines(AppConfigMutationService.PasteResult result) {
        String target = entityOf(result.targetForm());
        Set<Long> copied = new HashSet<>();
        for (var p : result.pieces()) copied.add(p.copy().getId());
        // who writes a value already: the target form's Inputs outside the paste, in tree order
        Map<String, String> writers = new HashMap<>();
        for (AppConfigObjectEntity r : inTreeOrder(result.targetForm())) {
            if (copied.contains(r.getId()) || !"DataFormElement".equals(kindOf(r))) continue;
            String b = value(r, "DataBinding");
            if (b != null) writers.putIfAbsent(b, r.getCode());
        }
        List<PasteLine> out = new ArrayList<>();
        for (var p : result.pieces()) {
            AppConfigObjectEntity copy = p.copy();
            String sourceCode = p.source().getCode();
            String code = copy.getCode();
            String source = entityOf(mutations.ownerOf(p.source()));
            boolean across = source != null && target != null && !source.equals(target);
            String kind = kindOf(copy);
            List<PasteLine> lines = new ArrayList<>();
            boolean rule = hasChild(copy, "VisibilityRule") || hasChild(copy, "ValidityRule")
                    || hasChild(copy, "EditabilityRule");
            if ("DataFormElement".equals(kind)) {
                String binding = value(copy, "DataBinding");
                boolean exists = true;
                if (across && binding != null) {
                    if (bindings.hasPath(target, binding)) {
                        List<String> flags = new ArrayList<>();
                        if ("true".equals(value(copy, "Mandatory"))) flags.add("copied: mandatory");
                        if ("false".equals(value(copy, "Editable"))) flags.add("not editable");
                        if (rule) flags.add("rules");
                        lines.add(new PasteLine(sourceCode, code, "MATCHED", "matched by name (" + label(source) + " → "
                                + label(target) + "): check that it means the same"
                                + (flags.isEmpty() ? "" : "; " + String.join(", ", flags))));
                    } else {
                        exists = false;
                        lines.add(new PasteLine(sourceCode, code, "MISSING", "no field " + binding + " on "
                                + label(target)));
                    }
                }
                if (binding != null && exists) {
                    String writer = writers.get(binding);
                    if (writer != null) {
                        lines.add(new PasteLine(sourceCode, code, "TWIN", "two pieces on one value (" + binding + "): "
                                + writer + " writes it, " + code + " is read-only"));
                    } else {
                        writers.put(binding, code);
                    }
                }
            } else if (across && ("Table".equals(kind) || "FormRef".equals(kind))) {
                boolean table = "Table".equals(kind);
                String link = value(copy, table ? "ParentReference" : "FormRefLink");
                String child = table ? rowEntity(copy) : formEntity(value(copy, "FormRefForm"));
                if (link != null && child != null) {
                    String to = bindings.referencedEntity(child, link);
                    if (!target.equals(to)) {
                        lines.add(new PasteLine(sourceCode, code, "LINK", "link " + link + " of " + label(child)
                                + " points at " + (to == null ? "nothing" : label(to)) + ", not " + label(target)));
                    }
                }
            }
            if (across && rule) {
                lines.add(new PasteLine(sourceCode, code, "RULE", "rule from another entity (" + label(source)
                        + "): check it"));
            }
            if (lines.isEmpty()) lines.add(new PasteLine(sourceCode, code, "FITS", null));
            out.addAll(lines);
        }
        return new PastePlan(true, null, out, result.removedReloads());
    }

    private String label(String entity) {
        return entity == null ? "?" : bindings.entityLabel(entity);
    }

    /** The entity of a table's rows: its row form's, else its list's. */
    private String rowEntity(AppConfigObjectEntity table) {
        String form = formEntity(value(table, "GridDataFormRef"));
        if (form != null) return form;
        String provider = value(table, "TableEntityProviderRef");
        if (provider == null) return null;
        for (AppConfigObjectEntity p : objectRepo.findAll()) {
            if ("EntityProvider".equals(kindOf(p)) && provider.equals(p.getCode())) {
                AppConfigObjectEntity e = child(p, "EntityProviderEntityType");
                return e == null ? null : e.getEnumValue();
            }
        }
        return null;
    }

    private String formEntity(String formCode) {
        if (formCode == null) return null;
        for (AppConfigObjectEntity f : objectRepo.findAll()) {
            if ("DataForm".equals(kindOf(f)) && formCode.equals(f.getCode())) return entityOf(f);
        }
        return null;
    }

    private String entityOf(AppConfigObjectEntity form) {
        AppConfigObjectEntity e = form == null ? null : child(form, "DataFormEntityType");
        return e == null ? null : e.getEnumValue();
    }

    private List<AppConfigObjectEntity> inTreeOrder(AppConfigObjectEntity node) {
        List<AppConfigObjectEntity> out = new ArrayList<>();
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(node).stream()
                .sorted(AppConfigObjectEntity.SIBLING_ORDER).toList()) {
            out.add(c);
            out.addAll(inTreeOrder(c));
        }
        return out;
    }

    private AppConfigObjectEntity child(AppConfigObjectEntity row, String type) {
        AppConfigObjectEntity found = null;
        for (AppConfigObjectEntity c : objectRepo.findByParentObject(row)) {
            if (type.equals(kindOf(c)) && (found == null || c.getId() > found.getId())) found = c;
        }
        return found;
    }

    private boolean hasChild(AppConfigObjectEntity row, String type) {
        return child(row, type) != null;
    }

    private String value(AppConfigObjectEntity row, String type) {
        AppConfigObjectEntity c = child(row, type);
        if (c == null) return null;
        String v = c.getCode() != null && !c.getCode().isBlank() ? c.getCode() : c.getEnumValue();
        return v == null || v.isBlank() ? null : v;
    }

    private static String kindOf(AppConfigObjectEntity row) {
        return row.getType() == null ? null : row.getType().getCode();
    }
}
