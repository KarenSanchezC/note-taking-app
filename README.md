# Note-Taking Service

A REST service for creating, reading, updating, deleting and listing notes, shared by multiple logged-in users.

- Users sign up and log in to get a token that is valid for **1 hour**.
- Every note records its **author** (from the login token, never from the request) and **who last modified it**.
- Any logged-in user can read, update and delete any note.
- A note's `content` is any JSON value, up to **5 MB**.
- Concurrent edits are detected with a `version` number: saving over someone else's newer change returns `409 Conflict`.

Spend more time on defining the data objects notes and users. I didn't want the author or editor of a note to be able to set by the customer. This is when I decided that authors/editors would need to be filled by the application so the authorization service and API was created.
Another issue that rose was if two users modified the same note at the same time. I added the version column for optimistic-locking

If I had more time, I would apply the permissions, where the author of the note can specify who can see a note, update a note or delete a note.
I would touch cases like can a user be offboarded? If he can, what happens to those notes.
