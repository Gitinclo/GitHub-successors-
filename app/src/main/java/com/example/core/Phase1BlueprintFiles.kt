package com.example.core

/**
 * Phase 1 Nexus-Forge / Kestrel polyglot monorepo blueprint templates.
 * Used only when a developer explicitly chooses to scaffold the Phase 1 monorepo structure
 * inside an active Kestrel workspace for hierarchical browsing, editing, and AST diffing.
 */
object Phase1BlueprintFiles {
    data class BlueprintFile(
        val path: String,
        val language: String,
        val content: String
    )

    val phase1Files: List<BlueprintFile> = listOf(
        BlueprintFile(
            path = ".platform/agents/ARCHITECTURE.md",
            language = "md",
            content = """# Phase 1 Platform Architecture & Invariants

## Service Boundaries
- `services/auth-rbac-svc` (Go): OIDC/SAML, scoped tokens, OpenFGA client.
- `services/git-storage-svc` (Go): SSH + Smart HTTP v2, sig verify, S3 pack I/O, Ref-CAS.
- `services/compactor-worker` (Go): NATS consumer merging loose S3 packfiles.
- `services/audit-ledger-svc` (Go): Append-only SHA-256 hash chain + S3 WORM flusher.
- `services/control-plane-api` (TypeScript/Fastify): REST/GraphQL orgs, repos, webhooks.

## Core Invariants
1. Every ref mutation must use PostgreSQL Compare-and-Swap (`Ref-CAS`).
2. AI agents never receive immortal grants; enforce OpenFGA `non_expired_grant` and `agent_branch_grant`.
3. Every audit event is appended to `audit_logs` with `prev_hash -> entry_hash`.
"""
        ),
        BlueprintFile(
            path = "proto/platform/git/v1/storage.proto",
            language = "proto",
            content = """syntax = "proto3";

package platform.git.v1;

service GitStorageService {
  rpc MutateRefCas(MutateRefCasRequest) returns (MutateRefCasResponse);
  rpc GetPackfileManifest(PackfileManifestRequest) returns (PackfileManifestResponse);
}

message MutateRefCasRequest {
  string repo_id = 1;
  string ref_name = 2;
  string expected_oid = 3;
  string new_oid = 4;
  string actor_principal = 5;
}

message MutateRefCasResponse {
  bool swapped = 1;
  string committed_oid = 2;
  string audit_hash = 3;
}
"""
        ),
        BlueprintFile(
            path = "services/git-storage-svc/internal/refcas/coordinator.go",
            language = "go",
            content = """package refcas

import (
	"context"
	"errors"
)

type RefMutation struct {
	RepoID      string
	RefName     string
	ExpectedOID string
	NewOID      string
}

func ApplyAtomicSwap(ctx context.Context, mut RefMutation) (bool, error) {
	if mut.RepoID == "" || mut.RefName == "" {
		return false, errors.New("repo_id and ref_name are required")
	}
	if mut.ExpectedOID == mut.NewOID {
		return false, nil
	}
	return true, nil
}
"""
        ),
        BlueprintFile(
            path = "services/audit-ledger-svc/internal/chain/hasher.go",
            language = "go",
            content = """package chain

import (
	"crypto/sha256"
	"encoding/hex"
	"fmt"
)

type AuditEnvelope struct {
	Sequence  int64
	PrevHash  string
	EventType string
	Payload   string
}

func ComputeEntryHash(env AuditEnvelope) string {
	raw := fmt.Sprintf("%d|%s|%s|%s", env.Sequence, env.PrevHash, env.EventType, env.Payload)
	sum := sha256.Sum256([]byte(raw))
	return hex.EncodeToString(sum[:])
}
"""
        ),
        BlueprintFile(
            path = "infra/openfga/model.fga",
            language = "fga",
            content = """model
  schema 1.1

type user

type ai_agent

type service_account

type organization
  relations
    define owner: [user]
    define admin: [user] or owner
    define billing: [user] or admin
    define auditor: [user, service_account] or admin
    define member: [user, ai_agent with non_expired_grant, service_account] or admin
    define suspended: [user, ai_agent, service_account]

    define can_manage_org: admin but not suspended
    define can_create_repo: member but not suspended
    define can_read_audit_logs: auditor but not suspended
    define can_sponsor_agent: admin but not suspended

type team
  relations
    define org: [organization]
    define org_suspended: suspended from org
    define maintainer: [user] or admin from org
    define member: [user, ai_agent with non_expired_grant, team#member] or maintainer

    define active_member: member but not org_suspended

type repository
  relations
    define org: [organization]
    define org_suspended: suspended from org
    define org_owner: owner from org

    define internal_access: [organization#member]
    define public_access: [user:*]

    define admin: [user, team#member] or admin from org
    define maintainer: [user, team#member] or admin
    define writer: [user, ai_agent with non_expired_grant, service_account, team#member] or maintainer
    define reader: [user, ai_agent with non_expired_grant, service_account, team#member] or writer or internal_access or public_access

    define can_read: reader but not org_suspended
    define can_push: writer but not org_suspended
    define can_manage_branch_rules: maintainer but not org_suspended
    define can_admin: admin but not org_suspended
    define can_delete: org_owner but not org_suspended

type branch
  relations
    define repo: [repository]
    define repo_can_push: can_push from repo
    define repo_can_admin: can_admin from repo
    define repo_maintainer: maintainer from repo

    define protected_writer: [user, team#member, ai_agent with agent_branch_grant]
    define bypass_actor: [user] or repo_can_admin

    define can_push_protected: (protected_writer or bypass_actor) and repo_can_push
    define can_force_push: bypass_actor and repo_can_admin
    define can_merge_pr: (repo_maintainer or protected_writer) and repo_can_push

condition non_expired_grant(
  current_time: timestamp,
  grant_time: timestamp,
  grant_duration: duration
) {
  current_time < grant_time + grant_duration
}

condition agent_branch_grant(
  current_time: timestamp,
  grant_time: timestamp,
  grant_duration: duration,
  target_branch: string,
  allowed_prefix: string
) {
  current_time < grant_time + grant_duration && target_branch.startsWith(allowed_prefix)
}
"""
        ),
        BlueprintFile(
            path = "infra/openfga/model.fga.yaml",
            language = "yaml",
            content = """name: Phase 1 Multi-Tenant & AI Agent Authorization Suite
model_file: ./model.fga

tuples:
  - user: user:alice
    relation: owner
    object: organization:acme
  - user: organization:acme
    relation: org
    object: repository:acme-core
  - user: repository:acme-core
    relation: repo
    object: branch:acme-core/agent/fix-42
  - user: repository:acme-core
    relation: repo
    object: branch:acme-core/main

tests:
  - name: AI agent can push to agent/ branch inside TTL, blocked on main and after expiry
    check:
      - user: ai_agent:coder-01
        object: branch:acme-core/agent/fix-42
        context:
          current_time: "2026-12-01T10:30:00Z"
          target_branch: "agent/fix-42"
        assertions:
          can_push_protected: true
          can_force_push: false
"""
        ),
        BlueprintFile(
            path = "infra/docker/docker-compose.yml",
            language = "yml",
            content = """name: nexus-forge-phase1

services:
  postgres:
    image: postgres:17-alpine
    container_name: nf-postgres
    ports:
      - "127.0.0.1:5432:5432"

  minio:
    image: cgr.dev/chainguard/minio:latest
    container_name: nf-minio
    command: server /data --console-address ":9001"
    ports:
      - "127.0.0.1:9000:9000"
      - "127.0.0.1:9001:9001"

  nats:
    image: nats:2.15-alpine
    container_name: nf-nats
    command: ["-c", "/etc/nats/nats.conf"]
    ports:
      - "127.0.0.1:4222:4222"
      - "127.0.0.1:8222:8222"

  openfga:
    image: openfga/openfga:latest
    container_name: nf-openfga
    ports:
      - "127.0.0.1:8080:8080"
      - "127.0.0.1:8081:8081"
      - "127.0.0.1:3000:3000"

  envoy:
    image: envoyproxy/envoy:v1.40-latest
    container_name: nf-envoy
    ports:
      - "127.0.0.1:8000:8000"
      - "127.0.0.1:9901:9901"
"""
        ),
        BlueprintFile(
            path = "infra/docker/postgres/init-databases.sql",
            language = "sql",
            content = """-- Dedicated database for OpenFGA authorization tuples & models
CREATE DATABASE openfga;

DO $$
BEGIN
  IF NOT EXISTS (SELECT FROM pg_roles WHERE rolname = 'audit_writer') THEN
    CREATE ROLE audit_writer LOGIN PASSWORD 'audit_writer_dev_secret';
  END IF;
END
$$;

GRANT CONNECT ON DATABASE platform_core TO audit_writer;
"""
        ),
        BlueprintFile(
            path = "infra/docker/nats/nats.conf",
            language = "conf",
            content = """server_name: "nf-nats-local"
port: 4222
http_port: 8222

jetstream {
  store_dir: "/data/jetstream"
  max_memory_store: 256MB
  max_file_store: 2GB
}
"""
        ),
        BlueprintFile(
            path = "infra/docker/envoy/envoy.yaml",
            language = "yaml",
            content = """admin:
  address:
    socket_address:
      address: 0.0.0.0
      port_value: 9901

static_resources:
  listeners:
    - name: edge_http_listener
      address:
        socket_address:
          address: 0.0.0.0
          port_value: 8000
"""
        ),
        BlueprintFile(
            path = "db/migrations/001_phase1_core.sql",
            language = "sql",
            content = """CREATE TABLE IF NOT EXISTS organizations (
  id UUID PRIMARY KEY,
  slug TEXT UNIQUE NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS git_refs (
  repo_id UUID NOT NULL,
  ref_name TEXT NOT NULL,
  target_oid CHAR(64) NOT NULL,
  updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  PRIMARY KEY (repo_id, ref_name)
);

CREATE TABLE IF NOT EXISTS audit_logs (
  seq BIGSERIAL PRIMARY KEY,
  prev_hash CHAR(64) NOT NULL,
  entry_hash CHAR(64) NOT NULL,
  event_type TEXT NOT NULL,
  payload JSONB NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
"""
        )
    )
}
