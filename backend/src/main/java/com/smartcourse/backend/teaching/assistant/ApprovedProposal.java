package com.smartcourse.backend.teaching.assistant;

import jakarta.persistence.*;

/** A later edit never changes the exact material or questions chosen for a previous handoff. */
@Entity
@Table(name="teaching_approved_proposal", uniqueConstraints=@UniqueConstraint(columnNames={"proposal_id","revision"}))
class ApprovedProposal {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY) Long id;
    @Column(name="proposal_id",nullable=false) Long proposalId;
    @Column(nullable=false) long revision;
    Long referenceId;
    @Column(nullable=false,columnDefinition="longtext") String content;
    protected ApprovedProposal() {}
    ApprovedProposal(TeachingProposal draft) {
        proposalId=draft.id;
        revision=draft.revision;
        referenceId=draft.referenceId;
        content=draft.content;
    }
}
