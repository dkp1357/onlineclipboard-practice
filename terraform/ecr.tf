# ---------------------------------------------------------------------------
# ECR repository for the backend Docker image.
#
# Tags are IMMUTABLE so the same git SHA can never be overwritten by a
# different image. Images are always tagged with the full git commit SHA,
# never "latest" (see .github/workflows/deploy.yml).
# ---------------------------------------------------------------------------

resource "aws_ecr_repository" "backend" {
  name = "${local.name}-backend"

  # A git SHA tag should always point at the same image.
  image_tag_mutability = "IMMUTABLE"

  # Lets `terraform destroy` delete the repo even if images are still in it.
  force_delete = true

  image_scanning_configuration {
    scan_on_push = true
  }

  tags = { Name = "${local.name}-backend" }
}

resource "aws_ecr_lifecycle_policy" "backend" {
  repository = aws_ecr_repository.backend.name

  policy = jsonencode({
    rules = [
      {
        rulePriority = 1
        description  = "Keep only the 10 most recent images"
        selection = {
          tagStatus   = "any"
          countType   = "imageCountMoreThan"
          countNumber = 10
        }
        action = { type = "expire" }
      }
    ]
  })
}
