# ---------------------------------------------------------------------------
# S3 buckets (both private; nothing is served directly from S3).
#
#   clips bucket    -> uploaded file clips, key "clips/<uuid>". The backend
#                      reaches it through the ECS task role (iam.tf).
#   frontend bucket -> static Next.js export uploaded by GitHub Actions,
#                      served through CloudFront with Origin Access Control.
#
# force_destroy = true lets `terraform destroy` remove the buckets even when
# they still contain files.
# ---------------------------------------------------------------------------

resource "aws_s3_bucket" "clips" {
  bucket        = local.clips_bucket_name
  force_destroy = true

  tags = { Name = local.clips_bucket_name }
}

resource "aws_s3_bucket_public_access_block" "clips" {
  bucket = aws_s3_bucket.clips.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_server_side_encryption_configuration" "clips" {
  bucket = aws_s3_bucket.clips.id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

# Safety net: if a clip row is removed from Postgres but its S3 object is
# somehow orphaned, delete the object after a week so it does not linger.
resource "aws_s3_bucket_lifecycle_configuration" "clips" {
  bucket = aws_s3_bucket.clips.id

  rule {
    id     = "expire-abandoned-clips"
    status = "Enabled"

    filter {}

    expiration {
      days = 7
    }
  }
}

# ---- Frontend static site bucket -------------------------------------------

resource "aws_s3_bucket" "frontend" {
  bucket        = local.frontend_bucket_name
  force_destroy = true

  tags = { Name = local.frontend_bucket_name }
}

resource "aws_s3_bucket_public_access_block" "frontend" {
  bucket = aws_s3_bucket.frontend.id

  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}
