package sciens.cyrodracs.camera;

import jakarta.persistence.*;

/**
 * What all versions of a lens share: producer, name, optics (lenses.md
 * L3.6). Same producer + same optics = same model; mount, period and
 * mechanics may differ per {@link CameraLens}.
 */
@Entity
@Table(name = "CAMERA_LENS_MODEL",
        indexes = @Index(name = "idx_camera_lens_model_producer", columnList = "producer_id"))
public class CameraLensModel {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne
    @JoinColumn(name = "producer_id")
    private CameraLensProducer producer;

    @Column(name = "name")
    private String name;

    /** Original text, e.g. "80–200". */
    @Column(name = "focal")
    private String focal;

    @Column(name = "focal_min")
    private Double focalMin;

    @Column(name = "focal_max")
    private Double focalMax;

    /** Original text. */
    @Column(name = "aperture")
    private String aperture;

    /** Largest opening (smallest f-number). */
    @Column(name = "aperture_min")
    private Double apertureMin;

    @Column(name = "aperture_max")
    private Double apertureMax;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind")
    private CameraLensKind kind;

    /** First year known. */
    @Column(name = "year")
    private Integer year;

    /** Last year known. */
    @Column(name = "year_to")
    private Integer yearTo;

    /** Original text, e.g. "4/3". */
    @Column(name = "elements_groups")
    private String elementsGroups;

    @Column(name = "milestone")
    private Boolean milestone;

    /** Some detail of the entry was not confirmed (source {@code doubt}, L16). */
    @Column(name = "doubtful")
    private Boolean doubtful;

    @Column(name = "source_key")
    private String sourceKey;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public CameraLensProducer getProducer() { return producer; }
    public void setProducer(CameraLensProducer producer) { this.producer = producer; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public String getFocal() { return focal; }
    public void setFocal(String focal) { this.focal = focal; }

    public Double getFocalMin() { return focalMin; }
    public void setFocalMin(Double focalMin) { this.focalMin = focalMin; }

    public Double getFocalMax() { return focalMax; }
    public void setFocalMax(Double focalMax) { this.focalMax = focalMax; }

    public String getAperture() { return aperture; }
    public void setAperture(String aperture) { this.aperture = aperture; }

    public Double getApertureMin() { return apertureMin; }
    public void setApertureMin(Double apertureMin) { this.apertureMin = apertureMin; }

    public Double getApertureMax() { return apertureMax; }
    public void setApertureMax(Double apertureMax) { this.apertureMax = apertureMax; }

    public CameraLensKind getKind() { return kind; }
    public void setKind(CameraLensKind kind) { this.kind = kind; }

    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }

    public Integer getYearTo() { return yearTo; }
    public void setYearTo(Integer yearTo) { this.yearTo = yearTo; }

    public String getElementsGroups() { return elementsGroups; }
    public void setElementsGroups(String elementsGroups) { this.elementsGroups = elementsGroups; }

    public Boolean getMilestone() { return milestone; }
    public void setMilestone(Boolean milestone) { this.milestone = milestone; }

    public Boolean getDoubtful() { return doubtful; }
    public void setDoubtful(Boolean doubtful) { this.doubtful = doubtful; }

    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
}
