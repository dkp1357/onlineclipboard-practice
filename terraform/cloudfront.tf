# ---------------------------------------------------------------------------
# CloudFront - one HTTPS URL (the *.cloudfront.net domain, no custom domain
# or ACM certificate needed) in front of two origins:
#
#   /*     -> S3 frontend bucket (static Next.js export, cached)
#   /api/* -> ALB (backend, caching disabled, all methods forwarded)
#
# Because the browser only talks to CloudFront on one origin, the frontend
# calls /api same-origin (NEXT_PUBLIC_API_URL stays empty) and CORS is only
# needed because the backend still echoes an Origin header.
# ---------------------------------------------------------------------------

# Managed CloudFront policies, looked up by name so the intent is readable.
data "aws_cloudfront_cache_policy" "optimized" {
  name = "Managed-CachingOptimized"
}

data "aws_cloudfront_cache_policy" "disabled" {
  name = "Managed-CachingDisabled"
}

data "aws_cloudfront_origin_request_policy" "all_viewer_except_host" {
  name = "Managed-AllViewerExceptHostHeader"
}

# Origin Access Control: lets this distribution - and only this distribution -
# read objects from the private frontend bucket.
resource "aws_cloudfront_origin_access_control" "frontend" {
  name                              = "${local.name}-frontend-oac"
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

data "aws_iam_policy_document" "frontend_bucket" {
  statement {
    sid       = "AllowCloudFrontRead"
    effect    = "Allow"
    actions   = ["s3:GetObject"]
    resources = ["${aws_s3_bucket.frontend.arn}/*"]

    principals {
      type        = "Service"
      identifiers = ["cloudfront.amazonaws.com"]
    }

    condition {
      test     = "StringEquals"
      variable = "AWS:SourceArn"
      values   = [aws_cloudfront_distribution.frontend.arn]
    }
  }
}

resource "aws_s3_bucket_policy" "frontend" {
  bucket = aws_s3_bucket.frontend.id
  policy = data.aws_iam_policy_document.frontend_bucket.json

  # Avoid a 403 window while the public access block is still being applied.
  depends_on = [aws_s3_bucket_public_access_block.frontend]
}

resource "aws_cloudfront_distribution" "frontend" {
  enabled             = true
  is_ipv6_enabled     = true
  default_root_object = "index.html"
  comment             = "${local.name}-frontend"

  # Origin 1: the private S3 frontend bucket.
  origin {
    origin_id                = "s3-frontend"
    domain_name              = aws_s3_bucket.frontend.bucket_regional_domain_name
    origin_access_control_id = aws_cloudfront_origin_access_control.frontend.id
  }

  # Origin 2: the ALB in front of the backend (plain HTTP inside AWS).
  origin {
    origin_id   = "alb-api"
    domain_name = aws_lb.api.dns_name

    custom_origin_config {
      http_port                = 80
      https_port               = 443
      origin_protocol_policy   = "http-only"
      origin_ssl_protocols     = ["TLSv1.2"] # required argument even though origin_protocol_policy is http-only
      origin_read_timeout      = 60
      origin_keepalive_timeout = 5
    }
  }

  # Default behavior: everything else -> static site in S3.
  default_cache_behavior {
    target_origin_id       = "s3-frontend"
    viewer_protocol_policy = "redirect-to-https"
    allowed_methods        = ["GET", "HEAD"]
    cached_methods         = ["GET", "HEAD"]
    compress               = true

    cache_policy_id = data.aws_cloudfront_cache_policy.optimized.id
  }

  # API behavior: /api/* -> ALB, never cached, all methods + headers forwarded.
  ordered_cache_behavior {
    path_pattern             = "/api/*"
    target_origin_id         = "alb-api"
    viewer_protocol_policy   = "redirect-to-https"
    allowed_methods          = ["GET", "HEAD", "OPTIONS", "PUT", "POST", "PATCH", "DELETE"]
    cached_methods           = ["GET", "HEAD"]
    compress                 = false
    cache_policy_id          = data.aws_cloudfront_cache_policy.disabled.id
    origin_request_policy_id = data.aws_cloudfront_origin_request_policy.all_viewer_except_host.id
  }

  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }

  # HTTPS works immediately on the CloudFront-generated domain (*.cloudfront.net).
  # A custom domain would need an ACM certificate (must be in us-east-1).
  viewer_certificate {
    cloudfront_default_certificate = true
  }

  tags = { Name = "${local.name}-frontend" }
}
