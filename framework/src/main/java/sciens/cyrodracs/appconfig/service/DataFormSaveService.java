package sciens.cyrodracs.appconfig.service;

import org.springframework.stereotype.Service;
import sciens.cyrodracs.appconfig.DataFormData;

/**
 * Saves a form (bug-fix plan B4) in two transactions, one after the
 * other: first {@link DataFormPersistenceService#checkBeforeSave}
 * (read-only: the filter expressions of selects, the visibility and the
 * validity rules are run there), then the write, which gets what the check
 * found out (the hidden elements). Expressions never run inside the write
 * transaction.
 */
@Service
public class DataFormSaveService {

    private final DataFormPersistenceService persistence;

    public DataFormSaveService(DataFormPersistenceService persistence) {
        this.persistence = persistence;
    }

    public DataFormData save(DataFormData data) {
        // The check hands the hidden elements to the write (FC1, validity.md VR5)
        DataFormPersistenceService.CheckedRecord check = persistence.checkBeforeSave(data);
        return data.getPendingChildren() != null && !data.getPendingChildren().isEmpty()
                ? persistence.saveWithChildren(data, check)
                : persistence.save(data, check);
    }
}
