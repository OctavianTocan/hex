package ly.anoma.hex.own

import ly.anoma.hex.keyboard.KeyShape

/** Same contact policy for the real key face and settings picture. A shape
 * changes the decorative stamp's room, never the existing key or touch target. */
internal fun buddyContact(shape:KeyShape,silhouette:Silhouette,borders:Boolean,round:Boolean):BuddyContact=when {
    shape==KeyShape.Honey -> BuddyContact.Honey
    shape==KeyShape.Space&&!borders -> BuddyContact.Space
    shape==KeyShape.Round&&(!borders||round) -> BuddyContact.Round
    !borders -> BuddyContact.Flat
    else -> when(silhouette) {
        Silhouette.Capsule,Silhouette.Leaf,Silhouette.Shield,Silhouette.Drop -> BuddyContact.Round
        Silhouette.Bevel,Silhouette.Slash,Silhouette.Hexagon,Silhouette.Point,Silhouette.Kite,Silhouette.Badge,Silhouette.Notch -> BuddyContact.Facet
        else -> BuddyContact.Flat
    }
}
