package sciens.cyrodracs.appconfig;

public enum DataFormEntityType {

    CAMERA_PRODUCER("sciens.cyrodracs.camera.CameraProducer"),
    CAMERA_LENS_MOUNT("sciens.cyrodracs.camera.CameraLensMount"),
    CAMERA_LENS_MOUNT_2_CAMERA_PRODUCER("sciens.cyrodracs.camera.CameraLensMount2CameraProducer"),
    CAMERA("sciens.cyrodracs.camera.Camera"),
    // Lenses (lenses.md L3, phase L1)
    PHOTO_EQUIPMENT_COMPANY("sciens.cyrodracs.camera.PhotoEquipmentCompany"),
    COMPANY_NAME("sciens.cyrodracs.camera.CompanyName"),
    CAMERA_LENS_PRODUCER("sciens.cyrodracs.camera.CameraLensProducer"),
    CAMERA_LENS_MODEL("sciens.cyrodracs.camera.CameraLensModel"),
    CAMERA_LENS("sciens.cyrodracs.camera.CameraLens");

    private final String fqcn;

    DataFormEntityType(String fqcn) {
        this.fqcn = fqcn;
    }

    public String getFqcn() { return fqcn; }
}
