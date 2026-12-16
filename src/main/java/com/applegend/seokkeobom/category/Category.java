package com.applegend.seokkeobom.category;

import jakarta.persistence.*;

@Entity
@Table(name = "categories")
public class Category {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, length = 40)
    private String name;

    /** food / program / contest 처럼 코드에서 쓰는 식별자 */
    @Column(nullable = false, unique = true, length = 40)
    private String slug;

    @Column(nullable = false)
    private Long templateId;

    @Column(nullable = false)
    private int sortOrder;

    /** 사용자가 만든 카테고리의 주인. 팀이 정한 기본 카테고리는 null */
    private Long ownerId;

    /** 사용자가 지운 카테고리. 이전 아이디어·결과물이 카테고리를 찾을 수 있도록 행은 남기고 목록에서만 숨긴다. */
    @Column(nullable = false, columnDefinition = "boolean default false")
    private boolean deleted;

    protected Category() {}

    public Category(String name, String slug, Long templateId, int sortOrder) {
        this.name = name;
        this.slug = slug;
        this.templateId = templateId;
        this.sortOrder = sortOrder;
    }

    /** 사용자가 직접 만든 카테고리 */
    public static Category custom(String name, String slug, Long templateId, Long ownerId, int sortOrder) {
        Category c = new Category(name, slug, templateId, sortOrder);
        c.ownerId = ownerId;
        return c;
    }

    public boolean isCustom() { return ownerId != null; }
    public Long getOwnerId() { return ownerId; }
    public boolean isDeleted() { return deleted; }
    public void rename(String name) { this.name = name; }
    public void markDeleted() { this.deleted = true; }

    public Long getId() { return id; }
    public String getName() { return name; }
    public String getSlug() { return slug; }
    public Long getTemplateId() { return templateId; }
    public int getSortOrder() { return sortOrder; }
}
