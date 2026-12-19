# ---------------------------------------------------------------------------
# RDS PostgreSQL - private subnets only, reachable only from the ECS instance.
#
# Flyway (already wired in the backend, spring.flyway.enabled=true) runs
# backend/src/main/resources/db/migration/V1__create_clips.sql automatically
# the first time the backend container starts. Nothing to run manually.
# ---------------------------------------------------------------------------

resource "aws_db_subnet_group" "main" {
  name       = "${local.name}-db-subnets"
  subnet_ids = aws_subnet.private[*].id

  tags = { Name = "${local.name}-db-subnets" }
}

resource "aws_db_instance" "postgres" {
  identifier = "${local.name}-postgres"

  engine         = "postgres"
  engine_version = var.postgres_version

  instance_class    = var.db_instance_class
  allocated_storage = 20 # GB, gp3; the free tier allows 20 GB
  storage_type      = "gp3"
  storage_encrypted = true

  db_name  = var.db_name
  username = var.db_username
  password = random_password.db.result

  db_subnet_group_name   = aws_db_subnet_group.main.name
  vpc_security_group_ids = [aws_security_group.rds.id]
  publicly_accessible    = false

  # Demo settings: single node, no automated backups, easy to destroy.
  multi_az                   = false
  backup_retention_period    = 0
  skip_final_snapshot        = true
  deletion_protection        = false
  auto_minor_version_upgrade = false
  apply_immediately          = true

  tags = { Name = "${local.name}-postgres" }
}
