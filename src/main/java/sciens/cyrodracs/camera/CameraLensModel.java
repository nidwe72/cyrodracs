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

    /**
     * One, a range or several focal lengths (L17.8). The old text columns
     * {@code focal} and {@code aperture} stay in the table until the topic
     * "Lens model update" but are no longer mapped (CW51A N8).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "focal_kind")
    private FocalKind focalKind;

    /** Focal length, or the first one (mm; a factor for converters). */
    @Column(name = "focal_min")
    private Double focalMin;

    /** Last focal length: only for VARIOFOCAL and RANGE. */
    @Column(name = "focal_max")
    private Double focalMax;

    /** Largest opening (smallest f-number). */
    @Column(name = "aperture_min")
    private Double apertureMin;

    /** Aperture at the long end: only for VARIOFOCAL and RANGE. */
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

    /** Number of lens elements. */
    @Column(name = "element_count")
    private Integer elements;

    /** Number of groups. */
    @Column(name = "group_count")
    private Integer groups;

    /**
     * Design as text, only where the two numbers do not say it all
     * ("5/?", "Triplet"); the source text "n/m" lives in
     * {@link #elements}/{@link #groups} (CW51A N7).
     */
    @Column(name = "elements_groups")
    private String design;

    @Column(name = "milestone")
    private Boolean milestone;

    /** Some detail of the entry was not confirmed (source {@code doubt}, L16). */
    @Column(name = "doubtful")
    private Boolean doubtful;

    /**
     * Free text; also what the old focal/aperture texts said beyond the
     * numbers, as "Focal: … · Aperture: …" (V0018).
     */
    @Column(name = "note", length = 1000)
    private String note;

    @Column(name = "source_key")
    private String sourceKey;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }

    public CameraLensProducer getProducer() { return producer; }
    public void setProducer(CameraLensProducer producer) { this.producer = producer; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }

    public FocalKind getFocalKind() { return focalKind; }
    public void setFocalKind(FocalKind focalKind) { this.focalKind = focalKind; }

    public Double getFocalMin() { return focalMin; }
    public void setFocalMin(Double focalMin) { this.focalMin = focalMin; }

    public Double getFocalMax() { return focalMax; }
    public void setFocalMax(Double focalMax) { this.focalMax = focalMax; }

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

    public Integer getElements() { return elements; }
    public void setElements(Integer elements) { this.elements = elements; }

    public Integer getGroups() { return groups; }
    public void setGroups(Integer groups) { this.groups = groups; }

    public String getDesign() { return design; }
    public void setDesign(String design) { this.design = design; }

    public Boolean getMilestone() { return milestone; }
    public void setMilestone(Boolean milestone) { this.milestone = milestone; }

    public Boolean getDoubtful() { return doubtful; }
    public void setDoubtful(Boolean doubtful) { this.doubtful = doubtful; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
}
