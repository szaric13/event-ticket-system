# 6. JWT for users, a shared token between services

**Context.** There was no authentication. The user was a query parameter, and anyone could confirm any booking
by guessing its number.

**Decision.** Booking and Inventory accept JWTs from an OpenID Connect provider. The user is the token's
subject. Creating events needs the scope `events:write`. Another user's booking looks like one that does not
exist (`404`), so numbers cannot be probed.

Inventory's `/internal` endpoints accept a shared token instead. A user's token would not do, because then
users could reserve tickets without a booking. They are also protected twice at network level: the load
balancer has no route to them, and the security group admits only Booking.

Locally there is no identity provider. Tokens are signed with a shared secret, which only the Compose file
sets. If neither that secret nor an issuer is configured, the services refuse to start.

**Costs.** The internal token is the same for all callers and rotating it means redeploying both services.
With more than one caller, use mutual TLS or tokens issued per service.
