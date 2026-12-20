package com.smartcourse.backend.teaching.service;

import com.smartcourse.backend.entity.KnowledgeNode;
import com.smartcourse.backend.teaching.dto.TeachingRequests.*;
import com.smartcourse.backend.teaching.entity.KnowledgeEdge;
import com.smartcourse.backend.teaching.knowledge.GraphCommands;
import org.springframework.stereotype.Service;

/** Original one-based API. All callers now share the course lock, revision and recovery journal. */
@Service
public class KnowledgeGraphService {
    private final GraphCommands commands;

    public KnowledgeGraphService(GraphCommands commands) {
        this.commands = commands;
    }

    public KnowledgeNode createNode(String auth, CreateKnowledgeNodeRequest input) {
        return commands.createNode(auth, input, null);
    }

    public KnowledgeNode updateNode(String auth, Long id, UpdateKnowledgeNodeRequest input) {
        return commands.updateNode(auth, id, input, null);
    }

    public void deleteNode(String auth, Long id) {
        commands.deleteNode(auth, id, null);
    }

    public KnowledgeEdge createEdge(String auth, CreateKnowledgeEdgeRequest input) {
        return commands.createEdge(auth, input, null);
    }

    public KnowledgeEdge updateEdge(String auth, Long id, UpdateKnowledgeEdgeRequest input) {
        return commands.updateEdge(auth, id, input, null);
    }

    public void deleteEdge(String auth, Long id) {
        commands.deleteEdge(auth, id, null);
    }
}
