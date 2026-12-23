# Terraform and deployment

> [!CAUTION]
> `terraform apply` in `environments/` creates resources that cost money. Nothing here has been applied, and
> automated deployment is switched off.

## Layout

```
infra/terraform/
  modules/
    platform/         the whole system; the other modules are its parts
    network/          VPC, three subnet tiers, NAT
    load-balancer/    ALB, routes, HTTPS
    ecs-service/      one service: repository, roles, logs, task, scaling
    database/  cache/  broker/
    monitoring/       alarms
    github-deploy/    the role GitHub Actions assumes
  environments/
    dev/  prod/       settings only
  localstack/         the part that can be applied locally
  testing/            mocked AWS responses
```

`dev` and `prod` call the same module, so they can differ in size but not in structure.

## Checking changes, free and offline

```bash
scripts/terraform-check.sh
```
```bash
scripts/localstack-test.sh
```

The first uses a mocked provider. The second applies to a container on your machine, using fake credentials that
are written into the configuration. Neither can reach an AWS account.

## Going live

Only with an AWS account, a budget alert and a decision to pay:

1. Create a private, encrypted, versioned S3 bucket for the state. Copy `backend.hcl.example` to `backend.hcl`
   and fill it in.
2. Choose an identity provider and note its issuer URL. For production, request an ACM certificate.
3. From `infra/terraform/environments/dev`:

   ```bash
   terraform init -backend-config=backend.hcl
   ```
   ```bash
   terraform plan -var jwt_issuer_uri=https://your-issuer -out=dev.tfplan
   ```

   Read the plan, then apply it. The services cannot start yet, because there are no images.
4. In GitHub, create the environment `dev`. Add yourself as a required reviewer, and set the variable
   `AWS_DEPLOY_ROLE_ARN` to the `deploy_role_arn` output.
5. Set the repository variable `AWS_DEPLOY_ENABLED` to `true`, and run the **Deploy to AWS** workflow by hand.

For a second environment in the same account, pass `github_oidc_provider_arn`; an account can have only one.

## How deployment works

GitHub gives the job a signed token stating its repository and environment. AWS checks it and returns credentials
that expire within the hour, so no AWS key is stored in GitHub. The role can push images, register task
definitions and update these three services. It can pass ECS only the roles these services already use, and it
cannot change infrastructure.

The workflow copies the current task definition, replaces the image with the one for this commit, and waits. If
the new tasks do not become healthy, ECS restores the previous version and the workflow fails. To go back to an
earlier version by hand, run the workflow from that commit's tag or branch.

Terraform ignores the running task definition for that reason. A change to settings in Terraform takes effect
with the next deployment.

## Removing an environment

`terraform destroy` works in `dev`. In `prod`, deletion protection has to be turned off and applied first.
