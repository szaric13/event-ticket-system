output "load_balancer_dns_name" {
  value = module.load_balancer.dns_name
}

output "cluster_name" {
  value = aws_ecs_cluster.this.name
}

output "repository_urls" {
  value = { for name, service in module.service : name => service.repository_url }
}

output "deploy_role_arn" {
  value = module.github_deploy.role_arn
}

output "database_settings" {
  value = { for name, database in module.database : name => database.settings }
}

output "nat_gateway_count" {
  value = module.network.nat_gateway_count
}
