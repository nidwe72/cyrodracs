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
    CAMERA_LENS("sciens.cyrodracs.camera.CameraLens"),
    // Versions and generations (lenses.md L18.19, phase A3a-1)
    CAMERA_LENS_VERSION("sciens.cyrodracs.camera.CameraLensVersion"),
    CAMERA_LENS_MOUNT_GENERATION("sciens.cyrodracs.camera.CameraLensMountGeneration"),
    // Shutters (lenses.md L18.8, L18.19, phase A4a)
    CAMERA_LENS_SHUTTER_PRODUCER("sciens.cyrodracs.camera.CameraLensShutterProducer"),
    CAMERA_LENS_SHUTTER("sciens.cyrodracs.camera.CameraLensShutter"),
    CAMERA_LENS_SHUTTER_SIZE("sciens.cyrodracs.camera.CameraLensShutterSize"),
    CAMERA_LENS_SHUTTER_OPTION("sciens.cyrodracs.camera.CameraLensShutterOption"),
    // Sources (lenses.md L18.13, phase B0, Sources list since B5)
    SOURCE("sciens.cyrodracs.camera.Source"),
    // Used-market prices (lenses.md L18.16, phase B5)
    CAMERA_LENS_MARKET_PRICE("sciens.cyrodracs.camera.CameraLensMarketPrice"),
    // Image formats and adapters (lenses.md L18.4, L18.6, phase B2)
    IMAGE_FORMAT("sciens.cyrodracs.camera.ImageFormat"),
    CAMERA_LENS_ADAPTER("sciens.cyrodracs.camera.CameraLensAdapter"),
    // Name list and model relations (lenses.md L18.11, phase B7)
    CAMERA_LENS_MODEL_NAME("sciens.cyrodracs.camera.CameraLensModelName"),
    CAMERA_LENS_MODEL_RELATION("sciens.cyrodracs.camera.CameraLensModelRelation"),
    // Company relations, brands and builders (lenses.md L18.9, phase B6)
    COMPANY_RELATION("sciens.cyrodracs.camera.CompanyRelation"),
    BRAND("sciens.cyrodracs.camera.Brand"),
    BRAND_OWNERSHIP("sciens.cyrodracs.camera.BrandOwnership"),
    CAMERA_LENS_MODEL_BUILDER("sciens.cyrodracs.camera.CameraLensModelBuilder"),
    // Lens facts (lenses.md L18.14, L18.16, phase B3)
    FILTER_SYSTEM("sciens.cyrodracs.camera.FilterSystem"),
    CAMERA_LENS_VERSION_FILTER_SYSTEM("sciens.cyrodracs.camera.CameraLensVersionFilterSystem"),
    LENS_HOOD("sciens.cyrodracs.camera.LensHood"),
    FOCUS_DRIVE("sciens.cyrodracs.camera.FocusDrive"),
    CAMERA_LENS_NOTE("sciens.cyrodracs.camera.CameraLensNote"),
    CAMERA_LENS_PRICE("sciens.cyrodracs.camera.CameraLensPrice"),
    // Constructions, types, features, patents (lenses.md L18.10, phase B8)
    CAMERA_LENS_CONSTRUCTION("sciens.cyrodracs.camera.CameraLensConstruction"),
    CAMERA_LENS_CONSTRUCTION_TYPE("sciens.cyrodracs.camera.CameraLensConstructionType"),
    CAMERA_LENS_FEATURE("sciens.cyrodracs.camera.CameraLensFeature"),
    CAMERA_LENS_CONSTRUCTION_FEATURE("sciens.cyrodracs.camera.CameraLensConstructionFeature"),
    PATENT("sciens.cyrodracs.camera.Patent"),
    CAMERA_LENS_CONSTRUCTION_PATENT("sciens.cyrodracs.camera.CameraLensConstructionPatent"),
    CAMERA_LENS_MODEL_CONSTRUCTION("sciens.cyrodracs.camera.CameraLensModelConstruction"),
    // Lens setup of a construction (lenses.md L18.10, phase B9)
    CAMERA_LENS_SURFACE("sciens.cyrodracs.camera.CameraLensSurface"),
    CAMERA_LENS_ASPHERIC_COEFFICIENT("sciens.cyrodracs.camera.CameraLensAsphericCoefficient"),
    CAMERA_LENS_ZOOM_POSITION("sciens.cyrodracs.camera.CameraLensZoomPosition"),
    CAMERA_LENS_ZOOM_GAP("sciens.cyrodracs.camera.CameraLensZoomGap"),
    // Lens lines (lenses.md L18.11, phase B10)
    CAMERA_LENS_LINE("sciens.cyrodracs.camera.CameraLensLine"),
    CAMERA_LENS_LINE_MEMBER("sciens.cyrodracs.camera.CameraLensLineMember"),
    // Old source keys (separation decisions SK and EK, phase S2a1: so the editor can store it before S2c)
    SOURCE_KEY_HISTORY("sciens.cyrodracs.camera.SourceKeyHistory");

    private final String fqcn;

    DataFormEntityType(String fqcn) {
        this.fqcn = fqcn;
    }

    public String getFqcn() { return fqcn; }
}
