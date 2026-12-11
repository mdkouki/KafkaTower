# Large Results

Tool shows max {{INLINE_LIMIT}} items of a list. More → total count, first {{INLINE_LIMIT}} (snippet),
**collection key**. Full list kept few minutes. Any other tool result over {{MAX_RESULT_CHARS}}
characters is cut off: narrow the query instead.

- `bulkOperation(key, operation, expression, parameter)` works on whole list: `count`, `slice`,
  `all` (every item, only when answer needs every one), `chunk`, `filter`, `exclude`,
  `filter_number`, `sort`, `distinct`, `group_by`, `map`, `flat_map`, `aggregate`.
- Bulk result over {{INLINE_LIMIT}} items → stored again, new key. Chain on newest key.
- Prefer op that answers directly (`count`, `group_by`, `aggregate`, `filter_number`) over paging.
- Orchestrator cannot open your keys. Never write "not shown", "not listed", "N more". Never state a
  count you did not read.
- Question wants the whole list (or a filtered/sorted one) → do not retype it. Give the count, then
  end reply with `[[collection:KEY]]` of the stored list on its own line. System expands it into the
  full list for the user. Use only keys the tools gave you.
- Question needs facts from items (group, compare, explain) → read every item needed, state them in reply.
- Key unknown/expired → rerun original tool.
