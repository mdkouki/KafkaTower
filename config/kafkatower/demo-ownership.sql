-- Demo data for the "kafkatower" service of compose.yml: demo teams, their members and the owner of every
-- demo topic. Runs once the app has started (Flyway has created the tables), via the kafkatower-seed service.
-- Idempotent: running it again changes nothing. Keep the users in step with the
-- APP_SECURITY_JAAS_USERS_* variables of compose.yml and the topics with config/kafka/init-topics.sh.
-- The cluster name 'demo' is the one of the KAFKA_CLUSTERS_DEMO_* variables of compose.yml.

-- 1. Users. The foreign keys need them before anyone has signed in; a real sign-in updates the row.
INSERT INTO ownership_users (id, display_name, last_login)
VALUES ('admin', 'admin', now()),
       ('user', 'user', now())
ON CONFLICT (id) DO NOTHING;

INSERT INTO ownership_users (id, display_name, last_login)
VALUES ('alice.orders', 'Alice (Orders)', now()),
       ('bob.orders', 'Bob (Orders)', now()),
       ('carol.fulfillment', 'Carol (Fulfillment)', now()),
       ('dave.fulfillment', 'Dave (Fulfillment)', now()),
       ('erin.logistics', 'Erin (Logistics)', now()),
       ('frank.logistics', 'Frank (Logistics)', now())
ON CONFLICT (id) DO NOTHING;

-- 2. Teams
INSERT INTO ownership_teams (name, deleted, created_at)
VALUES ('Orders', FALSE, now()),
       ('Fulfillment', FALSE, now()),
       ('Logistics', FALSE, now())
ON CONFLICT (name) DO NOTHING;

-- 3. Members
INSERT INTO ownership_team_members (team_id, user_id, direct, via_group)
SELECT t.id, m.user_id, TRUE, FALSE
FROM (VALUES ('Orders', 'alice.orders'),
             ('Orders', 'bob.orders'),
             ('Fulfillment', 'carol.fulfillment'),
             ('Fulfillment', 'dave.fulfillment'),
             ('Logistics', 'erin.logistics'),
             ('Logistics', 'frank.logistics')) AS m (team_name, user_id)
         JOIN ownership_teams t ON t.name = m.team_name
ON CONFLICT (team_id, user_id) DO NOTHING;

-- 4. Topic owners: every topic of init-topics.sh exactly once.
-- The *.v2 and inventory.* topics belong to Logistics, although their prefix looks like another team's.
INSERT INTO ownership_topic_owners (cluster_name, topic_name, team_id, assigned_at)
SELECT 'demo', o.topic_name, t.id, now()
FROM (VALUES ('Orders', 'orders.commands.confirmed'),
             ('Orders', 'orders.commands.provider'),
             ('Orders', 'orders.commands.participant'),
             ('Orders', 'orders.events'),
             ('Orders', 'finance.settlements'),
             ('Fulfillment', 'fulfillment.updates'),
             ('Fulfillment', 'fulfillment.command-replies'),
             ('Fulfillment', 'fulfillment.commands'),
             ('Fulfillment', 'fulfillment.client-updates'),
             ('Fulfillment', 'fulfillment.fast-track'),
             ('Fulfillment', 'platform.events'),
             ('Logistics', 'shipments.finance'),
             ('Logistics', 'logistics.status'),
             ('Logistics', 'orders.commands.provider.v2'),
             ('Logistics', 'fulfillment.updates.v2'),
             ('Logistics', 'inventory.snapshots.v2'),
             ('Logistics', 'inventory.snapshots'),
             ('Logistics', 'inventory.production')) AS o (team_name, topic_name)
         JOIN ownership_teams t ON t.name = o.team_name
ON CONFLICT (cluster_name, topic_name) DO NOTHING;

-- 5. History: the admin assigned every owner.
INSERT INTO ownership_history (cluster_name, topic_name, event_type, team_id, team_name, actor_id, actor_name, occurred_at)
SELECT w.cluster_name, w.topic_name, 'ADMIN_ASSIGNED', w.team_id, t.name, 'admin', 'admin', now()
FROM ownership_topic_owners w
         JOIN ownership_teams t ON t.id = w.team_id
WHERE w.cluster_name = 'demo'
  AND NOT EXISTS (SELECT 1
                  FROM ownership_history h
                  WHERE h.cluster_name = w.cluster_name
                    AND h.topic_name = w.topic_name
                    AND h.event_type = 'ADMIN_ASSIGNED');

-- 6. Two pending take requests, as RequestCreationService files them: the initiating team asks, the
-- counterparty and the owner at request time are the current owner, and there is no outcome yet.
INSERT INTO ownership_requests (request_type, cluster_name, topic_name, initiator_team_id, initiator_team_name,
                                counterparty_team_id, counterparty_team_name, owner_team_id, owner_team_name,
                                requester_id, requester_name, reason, created_at)
SELECT 'TAKE', 'demo', r.topic_name, initiator.id, initiator.name, owner.id, owner.name, owner.id, owner.name,
       u.id, u.display_name, r.reason, now() - r.age
FROM (VALUES ('Fulfillment', 'carol.fulfillment', 'orders.events', 'We publish most of the events on it now.', INTERVAL '2' DAY),
             ('Orders', 'alice.orders', 'inventory.production', 'Orders produces to it, we should own it.', INTERVAL '1' HOUR))
         AS r (initiator_team, requester_id, topic_name, reason, age)
         JOIN ownership_teams initiator ON initiator.name = r.initiator_team
         JOIN ownership_users u ON u.id = r.requester_id
         JOIN ownership_topic_owners current_owner ON current_owner.cluster_name = 'demo' AND current_owner.topic_name = r.topic_name
         JOIN ownership_teams owner ON owner.id = current_owner.team_id
WHERE owner.id <> initiator.id
  AND NOT EXISTS (SELECT 1
                  FROM ownership_requests q
                  WHERE q.cluster_name = 'demo'
                    AND q.topic_name = r.topic_name
                    AND q.initiator_team_id = initiator.id);
