output "load_balancer_dns_name" {
  value = module.platform.load_balancer_dns_name
}

output "cluster_name" {
  value = module.platform.cluster_name
}

output "repository_urls" {
  value = module.platform.repository_urls
}

output "deploy_role_arn" {
  description = "Set as AWS_DEPLOY_ROLE_ARN in the GitHub environment."
  value       = module.platform.deploy_role_arn
}
