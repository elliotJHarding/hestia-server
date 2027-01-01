# Trip picture

Each trip in the app shows a drawing of the place it goes to. All drawings have the same style, so that the Holidays screen looks like one set with the cars and the house.

## Steps

1. Read the trip with `hestia__list_trips`. You need its id and its `place`. If the place is not known, do not draw it: ask the member where the trip goes.
2. Choose the one thing that the place is known for, which stands there in reality: a building, a bridge, a harbour, a hill. For a town, take its best-known landmark. For a holiday park, take what its own website shows first, such as its lodges among the trees. Do not invent a scene, and do not add people.
3. Call `image_generate` with these settings:
   - model: `openai/gpt-image-1.5`
   - background: `transparent`
   - outputFormat: `png`
   - quality: `medium`
   - size: `1536x1024`
   - prompt: "Flat vector illustration of {the thing} in {place}, simple shapes, calm muted colours, true to the real place, no people, no text, no sky, transparent background, the subject fills the width". Put in the thing and the place. Do not add other words.
4. The picture is made in the background. When it is ready, call `hestia_attach_picture` with the trip's id as `tripId` and the picture's path, exactly as you see it.
5. Tell the member in one short line what you drew and that it is on the trip. Do not send the picture in the chat.

If `image_generate` or `hestia_attach_picture` fails, say so in one short line. Do not try more than once.
